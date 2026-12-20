package moi3.performance;

import java.util.Locale;
import java.util.Map;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Vehicle-feed presentation. DSI units are not inferred. */
public final class PerformanceValues {
    private static final String[] TYRE_WHEELS={"fl","fr","rl","rr"};
    private static final String TYRE_TARGET_PREFIX="tyre.target.";
    private Map<?,?> source=java.util.Collections.emptyMap();
    public String power(){return reading(source,"power",0,false);}
    public String powerUnit(){return unit(source,"power");}
    public String temperature(String id){
        return temperature(source,id);
    }
    static String temperature(Map<?,?> feed,String id){
        if(!readable(feed,id))return "--";
        try{
            double value=displayTemperature(feed,id,Double.parseDouble(get(feed,id+".raw","")));
            return Double.isFinite(value)?scaleLabel(value):"--";
        }catch(NumberFormatException invalid){return "--";}
    }

    private static String displayTemperatureUnit(Map<?,?> feed){
        // The factory preference can arrive after a valid reading or become unavailable during reconnect.
        return "F".equals(get(feed,"temperature.preference",""))?"F":"C";
    }

    static double displayTemperature(Map<?,?> feed,String id,double value){
        String unit=get(feed,id+".unit","");
        if(id.equals("gearbox")||unit.equals("enum:0"))unit="C";
        else if(unit.equals("enum:1"))unit="F";
        return convertTemperature(value,unit,displayTemperatureUnit(feed));
    }

    private static double convertTemperature(double value,String unit,String target){
        if(!Double.isFinite(value))return Double.NaN;
        if(unit.equals("C"))return target.equals("F")?value*1.8+32:value;
        if(unit.equals("F"))return target.equals("C")?(value-32)/1.8:value;
        return Double.NaN;
    }
    public double[] temperatureRange(String id){
        String target=displayTemperatureUnit(source);
        double[] fallback=target.equals("F")?new double[]{-4,356}:new double[]{-20,180};
        try{
            String unit=get(source,id+".scale.unit","");
            double minimum=convertTemperature(Double.parseDouble(get(source,id+".scale.min","")),unit,target);
            double maximum=convertTemperature(Double.parseDouble(get(source,id+".scale.max","")),unit,target);
            if(!Double.isFinite(minimum)||!Double.isFinite(maximum)||maximum<=minimum)return fallback;
            return new double[]{minimum,maximum};
        }catch(NumberFormatException unavailable){return fallback;}
    }
    /** Engine readiness from the displayed oil temperature: 2 ready from 90 °C, 1 warming up from 70 °C, 0 cold below, -1 when unknown. */
    static int engineState(String oilReading,String unit){
        try{
            double oil=Double.parseDouble(oilReading);
            if(!Double.isFinite(oil))return -1;
            boolean fahrenheit=unit.equals("°F");
            return oil>=(fahrenheit?194:90)?2:oil>=(fahrenheit?158:70)?1:0;
        }catch(NumberFormatException unavailable){return -1;}
    }
    static String scaleLabel(double value){return BigDecimal.valueOf(value).setScale(1,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
    static double temperatureFraction(String reading,double[] range){
        double span=range[1]-range[0];
        if(!Double.isFinite(span)||span<=0)return Double.NaN;
        try{
            double value=Double.parseDouble(reading);
            return Double.isFinite(value)?(value-range[0])/span:Double.NaN;
        }catch(NumberFormatException unavailable){return Double.NaN;}
    }
    /** Observed session maximum from the same SignalBook used by Data Monitor. */
    public double peakFraction(String id,double minimum,double maximum){
        try{double value=Double.parseDouble(get(source,id+".maximum",""));if(!Double.isFinite(value))return Double.NaN;
            if(!"voltage".equals(id)){
                value=displayTemperature(source,id,value);
                if(!Double.isFinite(value))return Double.NaN;
            }
            return Math.max(0,Math.min(1,(value-minimum)/(maximum-minimum)));
        }catch(RuntimeException unavailable){return Double.NaN;}
    }
    public String temperatureUnit(){return source.isEmpty()?"":temperatureUnit(source);}
    static String temperatureUnit(Map<?,?> feed){return "°"+displayTemperatureUnit(feed);}
    public final String rpm,gearbox,voltage,status;
    public final String rpmState,gearboxState,voltageState,voltageNeedle;
    public final String rpmUnit,gearboxUnit,voltageUnit,gearboxLabel,voltageStatus,tyresStatus;
    private final String[] tyres,tyreUnits,tyreStates;
    private PerformanceValues(String rpm,String gearbox,String voltage,String status,String rpmState,String gearboxState,String voltageState,
                              String rpmUnit,String gearboxUnit,String voltageUnit,String gearboxLabel,String needle,String voltageStatus,
                              String[] tyres,String[] tyreUnits,String[] tyreStates,String tyresStatus) {
        this.rpm=rpm;this.gearbox=gearbox;this.voltage=voltage;this.status=status;
        this.rpmState=rpmState;this.gearboxState=gearboxState;this.voltageState=voltageState;
        this.rpmUnit=rpmUnit;this.gearboxUnit=gearboxUnit;this.voltageUnit=voltageUnit;this.gearboxLabel=gearboxLabel;
        this.voltageNeedle=needle;this.voltageStatus=voltageStatus;this.tyres=tyres;this.tyreUnits=tyreUnits;this.tyreStates=tyreStates;this.tyresStatus=tyresStatus;
    }
    public String tyre(int index){return tyres[index];}
    public String tyreUnit(int index){return tyreUnits[index];}
    public String tyreState(int index){return tyreStates[index];}
    static String wheelTarget(Map<?,?> source,int index){
        String id=TYRE_TARGET_PREFIX+TYRE_WHEELS[index];
        if(!"VALID".equals(state(source,id))||!"true".equals(get(source,id+".valid",""))||
           !"true".equals(get(source,id+".supported","")))return "--";
        return TyrePressure.reading(get(source,id+".raw",""),get(source,id+".unit",""),get(source,"pressure.preference",""));
    }
    static int axleTargetWheel(Map<?,?> source,int index){
        int other=index^1;
        String own=wheelTarget(source,index),paired=wheelTarget(source,other);
        if("--".equals(own))return "--".equals(paired)?-1:other;
        if("--".equals(paired))return index;
        String ownId=TYRE_TARGET_PREFIX+TYRE_WHEELS[index],pairedId=TYRE_TARGET_PREFIX+TYRE_WHEELS[other];
        // The factory takes the higher required pressure for each axle. A callback has one shared unit.
        if(!get(source,ownId+".unit","").equals(get(source,pairedId+".unit","")))return index;
        try{return Integer.parseInt(get(source,ownId+".raw",""))>=Integer.parseInt(get(source,pairedId+".raw",""))?index:other;}
        catch(NumberFormatException invalid){return index;}
    }
    String tyreTarget(int index){int wheel=axleTargetWheel(source,index);return wheel<0?"--":wheelTarget(source,wheel);}
    String tyreTargetUnit(int index){
        int wheel=axleTargetWheel(source,index);
        return wheel<0?"":DisplayUnits.pressureUnit(get(source,"pressure.preference",""),TyrePressure.unit(get(source,TYRE_TARGET_PREFIX+TYRE_WHEELS[wheel]+".unit","")));
    }
    String tyreTemperature(int index){
        String id="t"+TYRE_WHEELS[index];
        if(!"VALID".equals(state(source,id))||!"true".equals(get(source,id+".valid",""))||
           !"true".equals(get(source,id+".supported","")))return "";
        String reading=temperature(id);
        return "--".equals(reading) ? "" : reading+" "+temperatureUnit();
    }
    boolean tyrePressureWarning(int index){
        String id="tyre.status."+TYRE_WHEELS[index];
        if("--".equals(tyre(index))||!"VALID".equals(state(source,id))||
           !"true".equals(get(source,id+".valid",""))||!"true".equals(get(source,id+".supported","")))return false;
        String wheelState=get(source,id+".raw","");
        // Skin2's RDKS value labels use the warning style for Low, Hard and Breakdown.
        return "2".equals(wheelState)||"3".equals(wheelState)||"4".equals(wheelState);
    }
    String commonTyrePressureUnit(){
        String common = "";
        for(int i=0;i<TYRE_WHEELS.length;i++){
            String measured = "--".equals(tyre(i)) ? "" : tyreUnit(i);
            String target = "--".equals(tyreTarget(i)) ? "" : tyreTargetUnit(i);
            if(!measured.isEmpty()){
                if(!common.isEmpty()&&!common.equals(measured))return "";
                common=measured;
            }
            if(!target.isEmpty()){
                if(!common.isEmpty()&&!common.equals(target))return "";
                common=target;
            }
        }
        return common;
    }
    private static String get(Map<?,?> feed,String key,String fallback){Object v=feed.get(key);return v instanceof String?(String)v:fallback;}
    private static String state(Map<?,?> feed,String id){return get(feed,id+".state","WAITING");}
    private static boolean readable(Map<?,?> feed,String id){String state=state(feed,id);return "VALID".equals(state)||"LAST KNOWN".equals(state);}
    private static String displayState(Map<?,?> feed,String id,String reading){String state=state(feed,id);return "VALID".equals(state)&&"--".equals(reading)?"INVALID":state;}
    private static String unit(Map<?,?> feed,String id){String unit=get(feed,id+".unit","?");return "?".equals(unit)||unit.startsWith("enum:")?"":unit;}
    private static String reading(Map<?,?> feed,String id,int decimals,boolean fixed) {
        if(!readable(feed,id))return "--";
        try {
            double v=Double.parseDouble(get(feed,id+".raw",""));if(!Double.isFinite(v))return "--";
            BigDecimal n=BigDecimal.valueOf(v).setScale(decimals,RoundingMode.HALF_UP);
            String text=fixed?n.toPlainString():n.stripTrailingZeros().toPlainString();
            return text.length()>7?String.format(Locale.ROOT,"%.2g",v):text;
        }catch(RuntimeException invalid){return "--";}
    }
    public static PerformanceValues fromFeed(Map<?,?> feed,boolean onCar) {
        String origin=get(feed,"origin","");
        if(!"1".equals(get(feed,"schema",""))||!"HMI".equals(origin))return unavailable("Data unavailable");
        String rpm=reading(feed,"rpm",0,false),gearbox=reading(feed,"gearbox",2,false),voltage=reading(feed,"voltage",2,true);
        if("F".equals(displayTemperatureUnit(feed))&&!"--".equals(gearbox))try{
            gearbox=BigDecimal.valueOf(Double.parseDouble(get(feed,"gearbox.raw",""))*1.8+32).setScale(1,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        }catch(RuntimeException invalid){gearbox="--";}
        String vs=displayState(feed,"voltage",voltage),needle="--";
        try {double value=Double.parseDouble(voltage);if(value>=VoltageScale.MIN&&value<=VoltageScale.MAX)needle=voltage;else vs+=" - outside dial range";}catch(NumberFormatException ignored){}
        String[] ids=TYRE_WHEELS,tyres=new String[4],units=new String[4],states=new String[4];
        for(int i=0;i<4;i++) {
            String sourceUnit=get(feed,ids[i]+".unit","?");
            units[i]=DisplayUnits.pressureUnit(get(feed,"pressure.preference",""),TyrePressure.unit(sourceUnit));
            tyres[i]=readable(feed,ids[i])?TyrePressure.reading(get(feed,ids[i]+".raw",""),sourceUnit,get(feed,"pressure.preference","")):"--";
            states[i]=displayState(feed,ids[i],tyres[i]);
        }
        String label="";
        String voltageNote="";
        PerformanceValues result=new PerformanceValues(rpm,gearbox,voltage,label,displayState(feed,"rpm",rpm),displayState(feed,"gearbox",gearbox),displayState(feed,"voltage",voltage),
            "rpm",temperatureUnit(feed),"V","Gearbox temperature",needle,voltageNote,tyres,units,states,label);
        result.source=new java.util.HashMap<Object,Object>(feed);return result;
    }
    public static PerformanceValues unavailable(String status){
        return new PerformanceValues("--","--","--","","WAITING","WAITING","WAITING","rpm","","V","Gearbox temperature","--","",
            new String[]{"--","--","--","--"},new String[]{"","","",""},new String[]{"WAITING","WAITING","WAITING","WAITING"},"");
    }
}
