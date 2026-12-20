package moi3.datamonitor;

import com.lge.mib3oi.dsi.base.ServiceManager;
import de.vw.mib.asl.clientapi.ASLClientAPIRegistry;
import de.vw.mib.asl.clientapi.car.offroad.*;
import de.vw.mib.asl.clientapi.car.tires.*;
import de.vw.mib.asl.clientapi.car.viewoptions.vehiclestates.CarVehicleStatesViewOptionsAPI;
import de.vw.mib.asl.framework.api.dsiproxy.*;
import org.dsi.ifc.carvehiclestates.*;
import org.dsi.ifc.base.DSIListener;
import org.osgi.framework.ServiceReference;
import java.util.*;

/** Visibility-owned subscriptions; existing factory DSI notifications are only observed. */
final class VehicleSources {
    private static final String[] DSI_IDS={"rpm","power","pressure","voltage","gearbox","dsi.power.kw","dsi.pedal","dsi.accel.lateral","dsi.accel.longitudinal","dsi.wheelAngle",
        DrivingDynamics.SPEED,DrivingDynamics.CLUSTER_SPEED,DrivingDynamics.OVERSTEER,DrivingDynamics.UNDERSTEER};
    static final Class<?> OBSERVED_LISTENER=DSICarVehicleStatesListener.class;
    final SignalBook book;
    private final DrivingDynamics dynamics;
    private final CurrentConsumptionSource currentConsumption;
    private volatile Set<String> wanted=Collections.emptySet();
    private DSIProxy proxy;private DSIProxyInterceptor interceptor;
    private CarOffroadAPI offroad;private CarTires tires;
    private final Set<Integer> temperatureAttributes=new HashSet<Integer>();
    private final Set<Integer> tireAttributes=new HashSet<Integer>();
    private long retry;
    private final CarOffroadAPI.Listener temperatureListener=new CarOffroadAPI.Listener.Adapter(){
        public void updateOilTemperature(boolean valid,OilTemperature value){if(wanted.contains("oil"))temperature("oil",valid,value);}
        public void updateCoolantTemperature(boolean valid,CoolantTemperature value){if(wanted.contains("coolant"))temperature("coolant",valid,value);}
    };
    private final CarTires.Listener tireListener=new CarTires.Listener.Adapter(){
        public void updateCurrentRDKWheelPressures(boolean valid,WheelPressures value) {
            pressures("",valid,value);
        }
        public void updateRequiredRDKWheelPressures(boolean valid,WheelPressures value) {
            pressures(SignalBook.TYRE_TARGET_PREFIX,valid,value);
        }
        public void updateRDKWheelStates(boolean valid,WheelStates value) {
            String[] ids=SignalBook.TYRE_STATUS_IDS;
            tyreStatus(ids[0],valid&&value!=null&&value.isFrontLeftSet(),value==null?null:value.getFrontLeft());
            tyreStatus(ids[1],valid&&value!=null&&value.isFrontRightSet(),value==null?null:value.getFrontRight());
            tyreStatus(ids[2],valid&&value!=null&&value.isRearLeftSet(),value==null?null:value.getRearLeft());
            tyreStatus(ids[3],valid&&value!=null&&value.isRearRightSet(),value==null?null:value.getRearRight());
        }
    };
    VehicleSources(SignalBook book){this.book=book;this.dynamics=new DrivingDynamics(book);this.currentConsumption=new CurrentConsumptionSource(book);}
    static long now(){return System.nanoTime()/1000000;}
    void reconcile(Set<String> next) {
        try{currentConsumption.reconcile(TileFeed.demand().contains(CurrentConsumptionSource.ID));}
        catch(RuntimeException error){failure("current consumption",error);}
        Set<String> previous=wanted;
        if(!previous.equals(next)) {
            dynamics.demand(next);
            wanted=Collections.unmodifiableSet(new HashSet<String>(next));retry=0;
            for(String id:previous)if(!next.contains(id))book.pause(id);
            for(String id:next)if(!previous.contains(id)){book.pause(id);book.waiting(id,"visible; awaiting callback");}
        }
        boolean needDsi=any(DSI_IDS),needTires=any("fl","fr","rl","rr"),needTargets=any(SignalBook.TYRE_TARGET_IDS);
        boolean needTyreStatus=any(SignalBook.TYRE_STATUS_IDS);
        // Tear down immediately; callbacks already queued are ignored by the wanted checks.
        if(!needDsi&&interceptor!=null)try{proxy.removeListenerInterceptor(OBSERVED_LISTENER,interceptor);interceptor=null;proxy=null;}catch(Exception error){failure("DSI unsubscribe",error);}
        if(!needTires)unwatchPressures(CarTires.Attributes.CurrentRDKWheelPressures);
        if(!needTargets)unwatchPressures(CarTires.Attributes.RequiredRDKWheelPressures);
        if(!needTyreStatus)unwatchPressures(CarTires.Attributes.RDKWheelStates);
        unwatchTemperature("oil",CarOffroadAPI.Attributes.OilTemperature);
        unwatchTemperature("coolant",CarOffroadAPI.Attributes.CoolantTemperature);
        if(now()<retry)return;retry=now()+5000;
        if(needDsi&&interceptor==null)try {
            proxy=DSIProxyFactory.getDSIProxyAPI().getDSIProxy();
            DSIProxyInterceptor candidate=new DSIProxyInterceptor(){
                public boolean before(String name,int instance,int method,Object[] args){return true;}
                public void after(String name,int instance,int method,Object[] args) {
                    if(args==null||instance!=0||wanted.isEmpty())return;
                    int flag=args.length>0&&args[args.length-1] instanceof Integer?(Integer)args[args.length-1]:0;
                    for(Object value:args) {
                        if(value instanceof DynamicVehicleInfoHighFrequent) {
                            DynamicVehicleInfoHighFrequent v=(DynamicVehicleInfoHighFrequent)value;
                            dynamics.accept(v,flag,now());
                            if(wanted.contains("rpm"))raw("rpm",v.engineSpeed,flag);
                            if(wanted.contains("power"))raw("power",v.powermeter,flag);
                            if(wanted.contains("pressure"))raw("pressure",v.absChargingAirPressure,flag);
                            if(wanted.contains("dsi.power.kw"))raw("dsi.power.kw",v.currentOutputPower,flag);
                            if(wanted.contains("dsi.pedal"))raw("dsi.pedal",v.acceleratorPosition,flag);
                            if(wanted.contains("dsi.accel.lateral"))raw("dsi.accel.lateral",v.lateralAcceleration,flag);
                            if(wanted.contains("dsi.accel.longitudinal"))raw("dsi.accel.longitudinal",v.longitudinalAcceleration,flag);
                            if(wanted.contains("dsi.wheelAngle"))raw("dsi.wheelAngle",v.wheelAngle,flag);
                        }else if(value instanceof DynamicVehicleInfoHighFrequentViewOptions){
                            dynamics.options((DynamicVehicleInfoHighFrequentViewOptions)value,flag);
                        }else if(value instanceof DynamicVehicleInfoMidFrequent) {
                            DynamicVehicleInfoMidFrequent v=(DynamicVehicleInfoMidFrequent)value;
                            if(wanted.contains("voltage"))book.observe("voltage",v.batteryVoltage,"V",
                                flag==DSIListener.ATTRVALIDFLAG_VALID&&v.batteryVoltage>0,true,"DSI Mid batteryVoltage",now());
                            if(wanted.contains("gearbox"))raw("gearbox",v.gearboxOilTemperature,flag);
                        }
                    }
                }
            };
            proxy.addListenerInterceptor(OBSERVED_LISTENER,candidate);interceptor=candidate;
        }catch(Exception error){failure("DSI observer",error);}
        boolean needOptions=dynamics.needsOptions();
        if(!needOptions&&!needTires&&!needTargets&&!needTyreStatus&&!any("oil","coolant"))return;
        try {
            ServiceReference ref=ServiceManager.bundleContext.getServiceReference(ASLClientAPIRegistry.class.getName());
            if(ref==null)return;
            ASLClientAPIRegistry registry=(ASLClientAPIRegistry)ServiceManager.bundleContext.getService(ref);
            if(any("oil","coolant")) {
                if(offroad==null)offroad=registry.getAPI(CarOffroadAPI.class,0);
                watchTemperature("oil",CarOffroadAPI.Attributes.OilTemperature);
                watchTemperature("coolant",CarOffroadAPI.Attributes.CoolantTemperature);
            }
            if(needTires||needTargets||needTyreStatus) {
                if(tires==null)tires=registry.getAPI(CarTires.class,0);
                if(needTires)watchPressures(CarTires.Attributes.CurrentRDKWheelPressures);
                if(needTargets)watchPressures(CarTires.Attributes.RequiredRDKWheelPressures);
                if(needTyreStatus)watchPressures(CarTires.Attributes.RDKWheelStates);
            }
            if(needOptions)dynamics.seed(registry.getAPI(CarVehicleStatesViewOptionsAPI.class,0).attributes());
        }catch(Exception error){failure("ASL subscription",error);}
    }
    private boolean any(String... ids){for(String id:ids)if(wanted.contains(id))return true;return false;}
    private void watchPressures(int attribute) {
        if(tireAttributes.contains(attribute))return;
        try{tires.attributes().subscribe(tireListener,attribute);tireAttributes.add(attribute);}
        catch(Exception error){failure("tyres subscribe",error);}
    }
    private void unwatchPressures(int attribute) {
        if(!tireAttributes.contains(attribute))return;
        try{tires.attributes().unsubscribe(tireListener,attribute);tireAttributes.remove(attribute);}
        catch(Exception error){failure("tyres unsubscribe",error);}
    }
    private void watchTemperature(String id,int attribute) {
        if(wanted.contains(id)&&!temperatureAttributes.contains(attribute)) {
            offroad.attributes().subscribe(temperatureListener,attribute);temperatureAttributes.add(attribute);
        }
    }
    private void unwatchTemperature(String id,int attribute) {
        if(!wanted.contains(id)&&temperatureAttributes.contains(attribute))try {
            offroad.attributes().unsubscribe(temperatureListener,attribute);temperatureAttributes.remove(attribute);
        }catch(Exception error){failure("temperature unsubscribe",error);}
    }
    private void failure(String operation,Exception error){System.err.println("[DATA MONITOR] "+operation+": "+error.getClass().getSimpleName());}
    void raw(String id,Object value,int flag){book.observe(id,value,"?",flag==DSIListener.ATTRVALIDFLAG_VALID,true,"validFlag="+flag+"; units/scaling unverified",now());}
    private void pressures(String prefix,boolean valid,WheelPressures value) {
        String unit=value!=null&&value.isUnitSet()?"enum:"+value.getUnit():"?";
        if(wanted.contains(prefix+"fl"))wheel(prefix+"fl",valid,value==null?null:value.getFrontLeft(),value!=null&&value.isFrontLeftSet(),unit);
        if(wanted.contains(prefix+"fr"))wheel(prefix+"fr",valid,value==null?null:value.getFrontRight(),value!=null&&value.isFrontRightSet(),unit);
        if(wanted.contains(prefix+"rl"))wheel(prefix+"rl",valid,value==null?null:value.getRearLeft(),value!=null&&value.isRearLeftSet(),unit);
        if(wanted.contains(prefix+"rr"))wheel(prefix+"rr",valid,value==null?null:value.getRearRight(),value!=null&&value.isRearRightSet(),unit);
    }
    void wheel(String id,boolean valid,Integer value,boolean set,String unit) {
        String flags="outerValid="+valid+" valueSet="+set+"; raw pressure integer";
        if(id.startsWith(SignalBook.TYRE_TARGET_PREFIX))book.observeSubscription(id,value,unit,valid&&set,flags,now());
        else book.observe(id,value,unit,valid&&set,true,flags,now());
    }
    private void tyreStatus(String id,boolean valid,Integer state) {
        if(wanted.contains(id))book.observeSubscription(id,state,"enum",valid,"ASL CarTires.RDKWheelStates",now());
    }
    void temperature(String id,boolean outer,Object value) {
        if(value==null){book.observe(id,null,"?",false,true,"outerValid="+outer+" container=null",now());return;}
        // Both supplier temperature contracts have the same getters; retain raw flags.
        try {
            Class<?> type=value instanceof OilTemperature?OilTemperature.class:CoolantTemperature.class;
            boolean set=(Boolean)type.getMethod("isValueSet").invoke(value),validSet=(Boolean)type.getMethod("isValidSet").invoke(value);
            boolean valid=(Boolean)type.getMethod("getValid").invoke(value),existsSet=(Boolean)type.getMethod("isExistentSet").invoke(value);
            boolean exists=(Boolean)type.getMethod("getExistent").invoke(value),unitSet=(Boolean)type.getMethod("isUnitSet").invoke(value);
            Object raw=type.getMethod("getValue").invoke(value);String unit=unitSet?"enum:"+type.getMethod("getUnit").invoke(value):"?";
            book.observe(id,raw,unit,outer&&set&&validSet&&valid,!(outer&&existsSet&&!exists),
                "outerValid="+outer+" valueSet="+set+" valid="+valid+"/set="+validSet+" exists="+exists+"/set="+existsSet,now());
        }catch(Exception error){book.note(id,"temperature decode: "+error.getClass().getSimpleName());}
    }
}
