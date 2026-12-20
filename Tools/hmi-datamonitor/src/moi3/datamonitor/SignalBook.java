package moi3.datamonitor;

import java.util.*;
import java.util.function.Consumer;

/** Callback observations, never poll-time freshness. Clock is supplied by the caller. */
public final class SignalBook {
    public static final long STALE_MS=10000;
    static final String NORMALIZED_TORQUE="drive.torque.normalized";
    static final String SAMPLED_TORQUE="drive.torque.sampled";
    static final String TYRE_TARGET_PREFIX="tyre.target.";
    static final String[] TYRE_TARGET_IDS={TYRE_TARGET_PREFIX+"fl",TYRE_TARGET_PREFIX+"fr",TYRE_TARGET_PREFIX+"rl",TYRE_TARGET_PREFIX+"rr"};
    static final String TYRE_STATUS_PREFIX="tyre.status.";
    static final String[] TYRE_STATUS_IDS={TYRE_STATUS_PREFIX+"fl",TYRE_STATUS_PREFIX+"fr",TYRE_STATUS_PREFIX+"rl",TYRE_STATUS_PREFIX+"rr"};
    public static final class Signal {
        public final String id,name,source;
        public String raw="--",unit="?",flags="no callback",type="",availability="NOT SUBSCRIBED";
        public long received=-1,count,expiresAt=Long.MAX_VALUE;public boolean valid,supported=true;
        private boolean subscriptionValue;
        private String diagnosticState="";
        public Double minimum,maximum;
        public Double scaleMinimum,scaleMaximum;public String scaleUnit="";
        Signal(String id,String name,String source){this.id=id;this.name=name;this.source=source;}
        Signal copy(){Signal s=new Signal(id,name,source);s.raw=raw;s.unit=unit;s.flags=flags;s.type=type;s.availability=availability;
            s.received=received;s.count=count;s.expiresAt=expiresAt;s.valid=valid;s.supported=supported;s.subscriptionValue=subscriptionValue;s.diagnosticState=diagnosticState;s.minimum=minimum;s.maximum=maximum;s.scaleMinimum=scaleMinimum;s.scaleMaximum=scaleMaximum;s.scaleUnit=scaleUnit;return s;}
        public String state(long now) {
            if(untimed())return now>=expiresAt?"STALE":diagnosticState;
            if(!supported)return "UNSUPPORTED";
            if(received<0)return availability;
            if(now>=expiresAt||!subscriptionValue&&now-received>STALE_MS)return "STALE";
            if(!diagnosticState.isEmpty())return diagnosticState;
            return valid?"VALID":"INVALID";
        }
        private boolean untimed(){return "RECORDED".equals(diagnosticState)||"CACHED".equals(diagnosticState);}
        public String age(long now){return untimed()||received<0?"--":String.format(Locale.ROOT,"%.1fs",Math.max(0,now-received)/1000d);}
        public String range(){return minimum==null?"--":number(minimum)+" / "+number(maximum);}
    }
    private final Map<String,Signal> entries=new LinkedHashMap<String,Signal>();
    private volatile Consumer<String> readingListener;
    private long observedRevision;
    public SignalBook() {
        add("rpm","Engine speed","DSI.High.engineSpeed");add("pressure","Charge pressure (abs)","DSI.High.absChargingAirPressure");
        add("voltage","Battery voltage","DSI.Mid.batteryVoltage");add("gearbox","Gearbox oil temp","DSI.Mid.gearboxOilTemperature");
        add("oil","Oil temperature","RSI.propulsion.primaryEngineOilTemperatureIndication");add("coolant","Coolant temperature","RSI.propulsion.primaryEngineCoolantTemperatureIndication");
        add("fl","Tyre front left","ASL.Tires.current.frontLeft");add("fr","Tyre front right","ASL.Tires.current.frontRight");
        add("rl","Tyre rear left","ASL.Tires.current.rearLeft");add("rr","Tyre rear right","ASL.Tires.current.rearRight");
        add(TYRE_TARGET_IDS[0],"Tyre target front left","ASL.Tires.required.frontLeft");
        add(TYRE_TARGET_IDS[1],"Tyre target front right","ASL.Tires.required.frontRight");
        add(TYRE_TARGET_IDS[2],"Tyre target rear left","ASL.Tires.required.rearLeft");
        add(TYRE_TARGET_IDS[3],"Tyre target rear right","ASL.Tires.required.rearRight");
        add(TYRE_STATUS_IDS[0],"TPMS status front left","ASL.Tires.RDKWheelStates.frontLeft");
        add(TYRE_STATUS_IDS[1],"TPMS status front right","ASL.Tires.RDKWheelStates.frontRight");
        add(TYRE_STATUS_IDS[2],"TPMS status rear left","ASL.Tires.RDKWheelStates.rearLeft");
        add(TYRE_STATUS_IDS[3],"TPMS status rear right","ASL.Tires.RDKWheelStates.rearRight");
        add("power","Power meter","DSI.High.powermeter");
        for(String id:new String[]{"tfl","tfr","trl","trr"})add(id,"Tyre temperature "+id,"DSI.CarComfort.RDKTireDisplay.wheelTemperatures");
        add("outside.temperature","Outside temperature (unfiltered)","Gateway_72.BCM1_Aussen_Temp_ungef");
        add("drive.torque","Summed hybrid drive torque","NativeCache.actual_torque");
        add(NORMALIZED_TORQUE,"Normalized summed hybrid drive torque","Gateway_77.MO_Mom_Ist_Summe");
        add(SAMPLED_TORQUE,"Sampled normalized drive torque","NativeCache.Gateway_77");
        add("generator.load","Generator utilization (percent inferred)","BEM_02.BEM_DFM");
        // Raw DSI siblings of the RSI sport signals (see SportSources.TABLE); same DSI callback as rpm.
        add("dsi.power.kw","Output power (DSI)","DSI.High.currentOutputPower");add("dsi.pedal","Accelerator position (DSI)","DSI.High.acceleratorPosition");
        add("dsi.accel.lateral","Lateral acceleration (DSI)","DSI.High.lateralAcceleration");add("dsi.accel.longitudinal","Longitudinal acceleration (DSI)","DSI.High.longitudinalAcceleration");
        add("dsi.wheelAngle","Wheel angle (DSI)","DSI.High.wheelAngle");
    }
    /** Bounded source lifetime, committed atomically with the callback observation. */
    public void observeUntil(String id,Object value,String unit,boolean valid,String flags,long received,long expiresAt){
        synchronized(this){record(id,value,unit,valid,true,flags,received).expiresAt=expiresAt;}
        readingChanged(id);
    }
    /** Current value of an active update-on-change subscription. Its owner clears it on disconnect or pause. */
    void observeSubscription(String id,Object value,String unit,boolean valid,String flags,long now){
        synchronized(this){record(id,value,unit,valid,true,flags,now).subscriptionValue=true;}
        readingChanged(id);
    }
    synchronized void recordReplay(String id,String value,String unit,String detail){
        record(id,value,unit,false,true,detail,0).diagnosticState="RECORDED";
    }
    synchronized void recordMcuSample(String id,String value,String unit,String detail,long received,long expiry){
        Signal signal=record(id,value,unit,false,true,detail,received);
        signal.expiresAt=expiry;
        signal.diagnosticState="SAMPLED";
    }
    synchronized void recordMcuCache(String id,Object value,String unit,String detail){
        record(id,value,unit,false,true,detail,0).diagnosticState="CACHED";
    }
    synchronized void recordMcuCacheUntil(String id,String value,String unit,String detail,long received,long expiry){
        Signal signal=record(id,value,unit,false,true,detail,received);
        signal.expiresAt=expiry;
        signal.diagnosticState="CACHED";
    }
    synchronized void defineMcuSource(String id,String name,String source){
        Signal existing=entries.get(id);
        if(existing==null||!existing.source.equals(source))add(id,name,source);
    }
    private void add(String id,String name,String source){entries.put(id,new Signal(id,name,source));}
    public synchronized void define(String id,String name,String source){if(!entries.containsKey(id))add(id,name,source);}
    public synchronized Signal signal(String id){Signal s=entries.get(id);return s==null?null:s.copy();}
    public synchronized Set<String> observedIds(){Set<String> ids=new HashSet<String>();for(Signal s:entries.values())if(s.count>0)ids.add(s.id);return ids;}
    public synchronized long observedRevision(){return observedRevision;}
    public synchronized List<Signal> core(){List<Signal> rows=new ArrayList<Signal>();for(Signal s:entries.values()){rows.add(s.copy());if(rows.size()==10)break;}return rows;}
    public synchronized List<Signal> signals(){List<Signal> copy=new ArrayList<Signal>();for(Signal s:entries.values())copy.add(s.copy());return copy;}
    public synchronized void waiting(String id,String note){Signal s=entries.get(id);s.availability="WAITING";if(s.received<0)s.flags=note;}
    public synchronized void note(String id,String note){Signal s=entries.get(id);if(s.received<0)s.flags=note;}
    public synchronized void pause(String id) {
        Signal s=entries.get(id);if(s==null)return;
        s.received=-1;s.raw="--";s.valid=false;s.diagnosticState="";s.supported=true;s.availability="NOT SUBSCRIBED";s.flags="not visible; collection paused";
    }
    /** API-declared range; independent of observed minimum/maximum and sample freshness. */
    public synchronized void bounds(String id,Object minimum,Object maximum,String unit){
        Signal s=entries.get(id);if(s==null||!(minimum instanceof Number)||!(maximum instanceof Number))return;
        double low=((Number)minimum).doubleValue(),high=((Number)maximum).doubleValue();
        if(Double.isFinite(low)&&Double.isFinite(high)&&high>low&&("C".equals(unit)||"F".equals(unit))){s.scaleMinimum=low;s.scaleMaximum=high;s.scaleUnit=unit;}
    }
    void setReadingListener(Consumer<String> listener){readingListener=listener;}

    private void readingChanged(String id){
        Consumer<String> listener=readingListener;
        if(listener!=null)listener.accept(id);
    }

    public void observe(String id,Object value,String unit,boolean valid,boolean supported,String flags,long now) {
        synchronized(this){record(id,value,unit,valid,supported,flags,now);}
        readingChanged(id);
    }

    private Signal record(String id,Object value,String unit,boolean valid,boolean supported,String flags,long now) {
        Signal s=entries.get(id);if(s.received<0)observedRevision++;if(!s.unit.equals(unit)){s.minimum=null;s.maximum=null;}
        s.count++;s.received=now;s.expiresAt=Long.MAX_VALUE;s.subscriptionValue=false;s.diagnosticState="";s.raw=value==null?"null":String.valueOf(value);
        s.type=value==null?"null":value.getClass().getSimpleName();s.unit=unit;s.supported=supported;s.flags=flags;
        Double numeric=value instanceof Number?((Number)value).doubleValue():null;
        s.valid=valid&&value!=null&&(numeric==null||Double.isFinite(numeric));
        if(s.valid&&supported&&numeric!=null) {
            s.minimum=s.minimum==null?numeric:Math.min(s.minimum,numeric);s.maximum=s.maximum==null?numeric:Math.max(s.maximum,numeric);
        }
        return s;
    }
    private static String number(double value){return String.format(Locale.ROOT,"%.3f",value).replaceAll("0+$","").replaceAll("\\.$","");}
}
