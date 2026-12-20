package moi3.datamonitor;

import de.vw.mib.asl.clientapi.car.viewoptions.FunctionState;
import de.vw.mib.asl.clientapi.car.viewoptions.vehiclestates.CarVehicleStatesViewOptionsAPI;
import de.vw.mib.asl.clientapi.car.viewoptions.vehiclestates.FunctionStateDynamicVehicleInfoHighFrequent;
import java.util.Set;
import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent;
import org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequentViewOptions;
import org.dsi.ifc.global.CarBCSpeed;
import org.dsi.ifc.global.CarConstants;
import org.dsi.ifc.global.CarViewOption;

/** Tile readings from the existing factory HighFrequent callback. */
final class DrivingDynamics {
    static final String SPEED="dsi.vehicleSpeed",CLUSTER_SPEED="dsi.clusterSpeed";
    static final String OVERSTEER="dsi.esp.oversteer",UNDERSTEER="dsi.esp.understeer";
    private static final int UNKNOWN=-1;
    private final SignalBook book;
    private boolean speed,clusterSpeed,oversteer,understeer,liveOptions;
    private int oversteerState=UNKNOWN,understeerState=UNKNOWN;

    DrivingDynamics(SignalBook book){
        this.book=book;
        book.define(SPEED,"Real vehicle speed","DSI.High.realVehicleSpeed");
        book.define(CLUSTER_SPEED,"Cluster speed","DSI.High.vehicleSpeed");
        book.define(OVERSTEER,"ESP oversteering","DSI.High.espOversteering");
        book.define(UNDERSTEER,"ESP understeering","DSI.High.espUndersteering");
    }

    synchronized void demand(Set<String> ids){
        if(!oversteer&&!understeer){
            oversteerState=understeerState=UNKNOWN;
            liveOptions=false;
        }
        speed=ids.contains(SPEED);
        clusterSpeed=ids.contains(CLUSTER_SPEED);
        oversteer=ids.contains(OVERSTEER);
        understeer=ids.contains(UNDERSTEER);
    }

    synchronized boolean needsOptions(){
        return !liveOptions&&(oversteer&&oversteerState==UNKNOWN||understeer&&understeerState==UNKNOWN);
    }

    synchronized void seed(CarVehicleStatesViewOptionsAPI.Attributes attributes){
        if(!needsOptions()||!attributes.isDynamicVehicleInfoHighFrequentValid())return;
        FunctionStateDynamicVehicleInfoHighFrequent data=attributes.getDynamicVehicleInfoHighFrequent();
        if(data==null)return;
        if(data.isEspOversteeringSet())oversteerState=state(data.getEspOversteering());
        if(data.isEspUndersteeringSet())understeerState=state(data.getEspUndersteering());
    }

    synchronized void options(DynamicVehicleInfoHighFrequentViewOptions data,int flag){
        if(!oversteer&&!understeer)return;
        liveOptions=true;
        int over=state(data.espOversteering,flag),under=state(data.espUndersteering,flag);
        if(oversteer&&over!=oversteerState)book.pause(OVERSTEER);
        if(understeer&&under!=understeerState)book.pause(UNDERSTEER);
        oversteerState=over;
        understeerState=under;
    }

    synchronized void accept(DynamicVehicleInfoHighFrequent data,int flag,long now){
        boolean valid=flag==DSIListener.ATTRVALIDFLAG_VALID;
        if(speed||clusterSpeed){
            // A tile snapshot can only see the pair from the same factory callback.
            synchronized(book){
                if(speed)observeSpeed(SPEED,data.realVehicleSpeed,flag,now);
                if(clusterSpeed)observeSpeed(CLUSTER_SPEED,data.vehicleSpeed,flag,now);
            }
        }
        if(oversteer)raw(OVERSTEER,data.espOversteering,oversteerState,flag,now);
        if(understeer)raw(UNDERSTEER,data.espUndersteering,understeerState,flag,now);
    }

    private void observeSpeed(String id,CarBCSpeed value,int flag,long now){
        String unit=value==null?"?":speedUnit(value.speedUnit);
        boolean valid=flag==DSIListener.ATTRVALIDFLAG_VALID&&value!=null&&
            value.speedValueState==CarConstants.BCVALUESTATE_VALID&&!unit.startsWith("enum:")&&
            Float.isFinite(value.speedValue)&&value.speedValue>=0;
        book.observe(id,value==null?null:value.speedValue,unit,valid,true,
            "validFlag="+flag+" speedValueState="+(value==null?"missing":value.speedValueState),now);
    }

    private void raw(String id,float value,int state,int flag,long now){
        book.observe(id,value,"raw",flag==DSIListener.ATTRVALIDFLAG_VALID&&state==CarConstants.VIEWOPTIONSTATE_NORMAL_OPERATION,
            state!=CarConstants.VIEWOPTIONSTATE_NOT_EXISTING,"validFlag="+flag+" viewOption="+state+"; units and scaling unverified",now);
    }

    private static int state(CarViewOption option,int flag){
        return option==null||flag!=DSIListener.ATTRVALIDFLAG_VALID?UNKNOWN:option.state;
    }

    private static int state(FunctionState option){
        if(option==null)return UNKNOWN;
        if(option.isIsExistentSet()&&!option.getIsExistent())return CarConstants.VIEWOPTIONSTATE_NOT_EXISTING;
        if(!option.isIsAvailableSet())return UNKNOWN;
        return option.getIsAvailable()?CarConstants.VIEWOPTIONSTATE_NORMAL_OPERATION:CarConstants.VIEWOPTIONSTATE_NOT_ACCESSIBLE;
    }

    static String speedUnit(int unit){
        if(unit==CarConstants.SPEEDUNIT_KMPH)return "km/h";
        if(unit==CarConstants.SPEEDUNIT_MPH)return "mph";
        return "enum:"+unit;
    }
}
