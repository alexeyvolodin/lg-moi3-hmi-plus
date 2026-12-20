package moi3.performance;

import java.util.function.BiFunction;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Display models for the 2026-11 live-signal tiles. Pure functions of one TileFeed snapshot; no widgets, no subscriptions.
 *
 * Stable page kinds:
 * dials 13 HV battery, 14 electric power/consumption, 15 yaw rate; text pages 17 vehicle status, 18 gear; page 19 fuel/battery levels.
 * Kind 16 (parking distance) was withdrawn from the picker: its id stays reserved, no tile, reading or demand exists for it.
 *
 * Rules shared by every reading: schema 1 and origin HMI only, state VALID or LAST KNOWN, valid and supported flags,
 * at least one callback, finite numbers, expected unit. Anything else is "--"; a missing signal is never shown as 0,
 * "closed" or "off".
 */
final class VehicleReadings {
    static final int SOC=13,ELECTRIC=14,YAW=15,STATUS=17,GEAR=18,FUEL=19,WHEEL=20,BRAKE=21,ACCELERATOR=22,RECUPERATION=23,OUTSIDE=24,TORQUE=25,GENERATOR=26;
    static final int RSI_REL_BOOST=27,RSI_MAX_BOOST=28,RSI_POWER=29,RSI_ABS_BOOST=30,ESP_UNDERSTEER=31,ESP_OVERSTEER=32,REAL_SPEED=33;
    static final int CAR_TORQUE=34;
    static final int ENGINE_SPEED=35,SHIFT_LIGHT=36;
    static final int RPM_MAX=8000,RPM_REDLINE=6500;
    static final int SHORT_CONSUMPTION_PRIMARY=37,SHORT_CONSUMPTION_SECONDARY=38;
    static final int LONG_CONSUMPTION_PRIMARY=39,LONG_CONSUMPTION_SECONDARY=40;
    static final int CURRENT_CONSUMPTION_PRIMARY=41,CLUSTER_SPEED=53;
    static final int INSTANT_CONSUMPTION=48;
    static final String TORQUE_NM="drive.torque", NORMALIZED_TORQUE="drive.torque.normalized",
                        SAMPLED_TORQUE="drive.torque.sampled";
    static final String CURRENT_GEAR_SIGNAL="gear.current";
    private static final String[] NORMALIZED_TORQUE_SOURCES={NORMALIZED_TORQUE,SAMPLED_TORQUE};
    private VehicleReadings(){}

    // ---- feed access ------------------------------------------------------------------------------------------------
    private static String field(Map<?,?> feed,String key){Object value=feed.get(key);return value instanceof String?(String)value:"";}
    /** Raw string of a usable signal, or null. */
    static String usable(Map<?,?> feed,String id){
        try{
            String state=field(feed,id+".state");
            if(!"1".equals(field(feed,"schema"))||!"HMI".equals(field(feed,"origin"))||!("VALID".equals(state)||"LAST KNOWN".equals(state))||
                !"true".equals(field(feed,id+".valid"))||!"true".equals(field(feed,id+".supported"))||Long.parseLong(field(feed,id+".count"))<1)return null;
            String raw=field(feed,id+".raw");return raw.isEmpty()||"null".equals(raw)||"--".equals(raw)?null:raw;
        }catch(RuntimeException unavailable){return null;}
    }
    private static Double number(Map<?,?> feed,String id){
        String raw=usable(feed,id);if(raw==null)return null;
        try{double v=Double.parseDouble(raw);return Double.isFinite(v)?v:null;}catch(RuntimeException bad){return null;}
    }
    private static Double freshNumber(Map<?,?> feed,String id,String unit){
        return "VALID".equals(field(feed,id+".state"))&&unit.equals(field(feed,id+".unit"))?number(feed,id):null;
    }
    private static String fixed(double value,int decimals){return BigDecimal.valueOf(value).setScale(decimals,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
    private static String hundredths(double value){return BigDecimal.valueOf(value).setScale(2,RoundingMode.HALF_UP).toPlainString();}

    static String remaining(Map<?,?> feed,int index){
        String unit=index==0?"L":"kWh";
        Double value=remainingAmount(feed,index);
        return value==null?"--":hundredths(value)+" "+unit;
    }
    static Double remainingAmount(Map<?,?> feed,int index){
        Double value=freshNumber(feed,index==0?"fuel.remaining":"battery.remainingEnergy",index==0?"L":"kWh");
        return value==null||value<0?null:value;
    }

    static String voltageSignal(Map<?,?> feed){
        String boardnet="boardnet.voltage", legacy="voltage";
        if(voltageNumber(feed,boardnet)==null)return legacy;
        if("VALID".equals(field(feed,boardnet+".state"))||voltageNumber(feed,legacy)==null)return boardnet;
        // A newer DSI callback can take over from a held boardnet reading.
        return received(feed,legacy)>received(feed,boardnet)?legacy:boardnet;
    }

    private static Double voltageNumber(Map<?,?> feed,String id){
        String unit=field(feed,id+".unit");
        if(!"V".equals(unit)&&!("voltage".equals(id)&&"?".equals(unit)))return null;
        Double value=number(feed,id);
        return value!=null&&value>0?value:null;
    }

    private static long received(Map<?,?> feed,String id){
        try{return Long.parseLong(field(feed,id+".received"));}
        catch(NumberFormatException missing){return -1;}
    }

    static String torqueSignal(Map<?,?> feed){
        if(freshNumber(feed,TORQUE_NM,"Nm")!=null)return TORQUE_NM;
        for(String signal:NORMALIZED_TORQUE_SOURCES){
            Double normalized=freshNumber(feed,signal,"normalized");
            if(normalized!=null&&Math.abs(normalized)<=509&&normalized==Math.rint(normalized))return signal;
        }
        return null;
    }

    static int torqueAxis(String signal){return signal==null||TORQUE_NM.equals(signal)?500:509;}

    // ---- dials ---------------------------------------------------------------------------------------------------------
    /** One dial reading. fraction is 0..1000 for the Instruments widget, clamped to the axis. */
    static final class Dial {
        final String text,unit;final double value,axisMin,axisMax;final boolean valid,outOfAxis;final int fraction;
        Dial(String text,String unit,double value,double axisMin,double axisMax,boolean valid,boolean outOfAxis,int fraction){
            this.text=text;this.unit=unit;this.value=value;this.axisMin=axisMin;this.axisMax=axisMax;this.valid=valid;this.outOfAxis=outOfAxis;this.fraction=fraction;
        }
        /** Needle angle on the shared 225..495 scale; the idle position (225) when invalid. */
        double angle(){return 225+fraction*0.27;}
    }
    private static Dial none(String unit,double min,double max){return new Dial("--",unit,Double.NaN,min,max,false,false,0);}
    private static Dial dial(double value,String unit,double min,double max,int decimals){
        double clamped=Math.max(min,Math.min(max,value));
        return new Dial(fixed(value,decimals),unit,value,min,max,true,value<min||value>max,(int)Math.round((clamped-min)/(max-min)*1000));
    }
    private static Dial indication(Map<?,?> feed,int kind,String sourceUnit,String unit,double max,int decimals){
        Double value=freshNumber(feed,drivingSignal(kind),sourceUnit);
        return value==null||value<0?none(unit,0,max):dial(value,unit,0,max,decimals);
    }
    private static Dial pressureDial(Map<?,?> feed,int kind,double barMax,int decimals){
        String source=field(feed,drivingSignal(kind)+".unit");
        String unit=DisplayUnits.pressureUnit(field(feed,"pressure.preference"),source);
        if(!(source.equals("bar")||source.equals("psi")||source.equals("kPa")))return none(unit,0,barMax);
        double maximum=DisplayUnits.pressure(barMax,"bar",unit);
        Double value=freshNumber(feed,drivingSignal(kind),source);
        return value==null||value<0?none(unit,0,maximum):dial(DisplayUnits.pressure(value,source,unit),unit,0,maximum,decimals);
    }
    private static String consumptionSignal(int kind){
        switch(kind){
            case CURRENT_CONSUMPTION_PRIMARY:return "consumption.current.primary";
            case SHORT_CONSUMPTION_PRIMARY:return "consumption.short.primary";
            case SHORT_CONSUMPTION_SECONDARY:return "consumption.short.secondary";
            case LONG_CONSUMPTION_PRIMARY:return "consumption.long.primary";
            case LONG_CONSUMPTION_SECONDARY:return "consumption.long.secondary";
            case INSTANT_CONSUMPTION:return "consumption.current";
            default:throw new IllegalArgumentException("Consumption dial kind "+kind);
        }
    }

    private enum ConsumptionUnit {
        l_per_100km("L/100 km",0,20),
        km_per_l("km/L",0,40),
        l_per_h("L/h",0,20),
        mpg_UK("mpg UK",0,100),
        mpg_US("mpg US",0,80),
        gallon_per_h("gal/h",0,8),
        kg_per_100km("kg/100 km",0,20),
        km_per_kg("km/kg",0,40),
        kg_per_h("kg/h",0,20),
        m3_per_100km("m³/100 km",0,20),
        km_per_m3("km/m³",0,40),
        m3_per_h("m³/h",0,20),
        miles_per_lbs("mi/lb",0,40),
        lbs_per_h("lb/h",0,40),
        miles_per_yard3("mi/yd³",0,40),
        yard3_per_h("yd³/h",0,20),
        kWh_per_100km("kWh/100 km",-10,50),
        km_per_kWh("km/kWh",0,12),
        kWh_per_mile("kWh/mi",-0.2,0.6,2),
        miles_per_kWh("mi/kWh",0,8),
        kW("kW",-20,60),
        miles_per_kg("mi/kg",0,40),
        miles_per_m3("mi/m³",0,40),
        mpge_US("MPGe",0,160);
        final String label;
        final double min,max;
        final int decimals;
        ConsumptionUnit(String label,double min,double max){this(label,min,max,1);}
        ConsumptionUnit(String label,double min,double max,int decimals){
            this.label=label;this.min=min;this.max=max;this.decimals=decimals;
        }
    }

    private static Dial consumption(Map<?,?> feed,int kind){
        String id=consumptionSignal(kind);
        String rawUnit=field(feed,id+".unit");
        Double value=freshNumber(feed,id,rawUnit);
        ConsumptionUnit unit;
        try{unit=ConsumptionUnit.valueOf(rawUnit);}
        catch(IllegalArgumentException unknown){
            if(kind==CURRENT_CONSUMPTION_PRIMARY){
                return value==null||value<0||rawUnit.trim().isEmpty()?none("",0,20):dial(value,rawUnit,0,20,1);
            }
            ConsumptionUnit fallback=kind==SHORT_CONSUMPTION_PRIMARY||kind==LONG_CONSUMPTION_PRIMARY||kind==INSTANT_CONSUMPTION?
                ConsumptionUnit.l_per_100km:ConsumptionUnit.kWh_per_100km;
            return none(fallback.label,fallback.min,fallback.max);
        }
        return value==null||value<0&&(kind==CURRENT_CONSUMPTION_PRIMARY||unit.min>=0)?none(unit.label,unit.min,unit.max):
            dial(value,unit.label,unit.min,unit.max,unit.decimals);
    }

    /** Selected speed in km/h, NaN unless the signal is fresh and in a known unit. */
    static double speedKmh(Map<?,?> feed,int kind){
        String signal=drivingSignal(kind);
        String unit=field(feed,signal+".unit");
        boolean mph=unit.equals("mph");
        if(!mph&&!unit.equals("km/h"))return Double.NaN;
        Double speed=freshNumber(feed,signal,unit);
        return speed!=null&&speed>=0?(mph?speed*1.609344:speed):Double.NaN;
    }
    /** Arrival time of the latest speed sample on the clock of {@code now}. */
    static long speedSampleMs(Map<?,?> feed,int kind,long now){
        long sample=received(feed,drivingSignal(kind));
        return sample>=0&&sample<=now+50?sample:now;
    }
    static boolean reverseGear(Map<?,?> feed){
        return "VALID".equals(field(feed,"gear.reverse.state"))&&"active".equals(usable(feed,"gear.reverse"));
    }

    static boolean drivingDial(int kind){return kind>=RSI_REL_BOOST&&kind<=RSI_ABS_BOOST||kind==REAL_SPEED||kind==CLUSTER_SPEED;}

    static double[] drivingExtrema(Map<?,?> feed,int kind){
        Dial reading=dial(feed,kind);
        if(!reading.valid)return new double[]{Double.NaN,Double.NaN};
        String id=drivingSignal(kind);
        return new double[]{drivingFraction(field(feed,id+".minimum"),field(feed,id+".unit"),reading),drivingFraction(field(feed,id+".maximum"),field(feed,id+".unit"),reading)};
    }

    private static double drivingFraction(String raw,String sourceUnit,Dial reading){
        try{
            double value=Double.parseDouble(raw);
            if(sourceUnit.equals("bar")||sourceUnit.equals("psi")||sourceUnit.equals("kPa"))value=DisplayUnits.pressure(value,sourceUnit,reading.unit);
            else if(sourceUnit.equals("km/h")||sourceUnit.equals("mph"))value=DisplayUnits.speed(value,sourceUnit,reading.unit);
            return Double.isFinite(value)?Math.max(0,Math.min(1,(value-reading.axisMin)/(reading.axisMax-reading.axisMin))):Double.NaN;
        }catch(NumberFormatException invalid){return Double.NaN;}
    }
    static Dial dial(Map<?,?> feed,int kind,boolean horsepower){
        Dial reading=dial(feed,kind);
        if(kind!=RSI_POWER||!horsepower)return reading;
        double value=DisplayUnits.horsepower(reading.value);
        double maximum=DisplayUnits.horsepower(reading.axisMax);
        if(!Double.isFinite(value))return none("hp",0,maximum);
        return new Dial(fixed(value,1),"hp",value,0,maximum,true,reading.outOfAxis,reading.fraction);
    }

    static Dial dial(Map<?,?> feed,int kind){
        switch(kind){
            case 1:{
                Double value=voltageNumber(feed,voltageSignal(feed));
                if(value==null)return none("V",0,16);
                int fraction=(int)Math.round(Math.min(value,16)/16*1000);
                return new Dial(hundredths(value),"V",value,0,16,true,value>16,fraction);
            }
            case ENGINE_SPEED:{
                // The validated DSI High engineSpeed is already expressed in RPM. Older feeds label it "?".
                String unit=field(feed,"rpm.unit");
                Double value="?".equals(unit)||"rpm".equals(unit)||"1/min".equals(unit)?freshNumber(feed,"rpm",unit):null;
                return value==null||value<0?none("rpm",0,RPM_MAX):dial(value,"rpm",0,RPM_MAX,0);
            }
            case RSI_REL_BOOST:return indication(feed,kind,"percent","%",100,1);
            case RSI_MAX_BOOST:return pressureDial(feed,kind,6.3,1);
            case RSI_POWER:return indication(feed,kind,"kW","kW",300,1);
            case RSI_ABS_BOOST:return pressureDial(feed,kind,5.1,2);
            case REAL_SPEED:
            case CLUSTER_SPEED:{
                String source=field(feed,drivingSignal(kind)+".unit"),unit=DisplayUnits.speedUnit(field(feed,"speed.preference"),source);
                if(!(source.equals("km/h")||source.equals("mph")))return none(unit,0,240);
                Double value=freshNumber(feed,drivingSignal(kind),source);
                double max=unit.equals("mph")?160:240;
                return value==null||value<0?none(unit,0,max):dial(DisplayUnits.speed(value,source,unit),unit,0,max,0);
            }
            case OUTSIDE:{
                Double v=number(feed,"outside.temperature");boolean f="F".equals(field(feed,"temperature.preference"));
                double low=f?-58:-50,high=f?176:80;
                if(v==null||!"C".equals(field(feed,"outside.temperature.unit"))||v < -50||v > 76)return none(f?"°F":"°C",low,high);
                return dial(f?v*1.8+32:v,f?"°F":"°C",low,high,1);
            }
            case TORQUE:
            case CAR_TORQUE:{
                String signal=torqueSignal(feed);
                int axis=torqueAxis(signal);
                if(signal==null)return none("",-axis,axis);
                String unit=TORQUE_NM.equals(signal)?"Nm":SAMPLED_TORQUE.equals(signal)?"Norm. sample":"Normalized";
                return dial(number(feed,signal),unit,-axis,axis,0);
            }
            case GENERATOR:{
                Double v=number(feed,"generator.load");
                if(v==null||!"VALID".equals(field(feed,"generator.load.state"))||!"percent_estimated".equals(field(feed,"generator.load.unit"))||v<0||v>100)return none("% (est.)",0,100);
                return dial(v,"% (est.)",0,100,1);
            }
            case SOC:{
                Double v=number(feed,"soc");if(v==null||!"percent".equals(field(feed,"soc.unit"))||v<0||v>100)return none("%",0,100);
                return dial(v,"%",0,100,0);
            }
            case ELECTRIC:{
                String unit=field(feed,"elec.unit");Double v=number(feed,"elec");
                // The car answers this element with kW or kWh_per_100km; each has its own axis and label, neither is converted.
                if(v!=null&&unit.equals("kW"))return dial(v,"kW",-60,120,1);
                if(v!=null&&unit.equals("kWh_per_100km"))return dial(v,"kWh/100km",-50,50,1);
                return none("kW",-60,120);
            }
            case WHEEL:{
                Double v=number(feed,"frontWheelAngle");if(v==null||!"degree".equals(field(feed,"frontWheelAngle.unit"))||v < -54||v > 54)return none("°",-54,54);
                Dial d=dial(v,"°",-54,54,1);return new Dial(d.text,d.unit,d.value,d.axisMin,d.axisMax,true,false,1000-d.fraction);
            }
            case BRAKE:{
                Double v=number(feed,"brakePressure");String source=field(feed,"brakePressure.unit"),unit=DisplayUnits.pressureUnit(field(feed,"pressure.preference"),source);
                // Before the first pressure callback there may be no source or display unit.
                // Keep the unavailable dial's scale finite while leaving its unit unknown.
                if(!(unit.equals("bar")||unit.equals("psi")||unit.equals("kPa")))return none("",0,300);
                if(v==null||!"bar".equals(source)||v < -30||v > 276.6)return none(unit,0,DisplayUnits.pressure(300,"bar",unit));
                // Presentation axis 0..300 bar; accept the captured RSI sensor range -30..276.6 bar.
                return dial(DisplayUnits.pressure(v,source,unit),unit,0,DisplayUnits.pressure(300,"bar",unit),1);
            }
            case ACCELERATOR:{
                Double v=number(feed,"acceleratorPosition");return v==null||!"percent".equals(field(feed,"acceleratorPosition.unit"))||v<0||v>101.6?none("%",0,100):dial(v,"%",0,100,1);
            }
            case YAW:{
                Double v=number(feed,"yaw");if(v==null||!"degree/s".equals(field(feed,"yaw.unit")))return none("°/s",-60,60);
                return dial(v,"°/s",-60,60,1);
            }
            case CURRENT_CONSUMPTION_PRIMARY:
            case SHORT_CONSUMPTION_PRIMARY:
            case SHORT_CONSUMPTION_SECONDARY:
            case LONG_CONSUMPTION_PRIMARY:
            case LONG_CONSUMPTION_SECONDARY:
            case INSTANT_CONSUMPTION:return consumption(feed,kind);
            default:throw new IllegalArgumentException("Dial kind "+kind);
        }
    }
    /** Feed ids a dial or text page needs; this is the visible-demand set. */
    static List<String> demand(int kind){
        String driving=drivingSignal(kind);if(driving!=null)return java.util.Collections.singletonList(driving);
        switch(kind){
            case 1:return Arrays.asList("boardnet.voltage","voltage");
            case OUTSIDE:return Arrays.asList("outside.temperature");
            case CAR_TORQUE:
            case TORQUE:return Arrays.asList(TORQUE_NM,NORMALIZED_TORQUE,SAMPLED_TORQUE);
            case GENERATOR:return Arrays.asList("generator.load");
            case WHEEL:return Arrays.asList("frontWheelAngle");
            case BRAKE:return Arrays.asList("brakePressure");
            case ACCELERATOR:return Arrays.asList("acceleratorPosition");
            case RECUPERATION:return Arrays.asList("recuperation");
            case SOC:return Arrays.asList("soc");
            case ELECTRIC:return Arrays.asList("elec");
            case YAW:return Arrays.asList("yaw");
            case CURRENT_CONSUMPTION_PRIMARY:
            case SHORT_CONSUMPTION_PRIMARY:
            case SHORT_CONSUMPTION_SECONDARY:
            case LONG_CONSUMPTION_PRIMARY:
            case LONG_CONSUMPTION_SECONDARY:
            case INSTANT_CONSUMPTION:return Collections.singletonList(consumptionSignal(kind));
            case FUEL:return Arrays.asList("fuel","soc","fuel.remaining","battery.remainingEnergy");
            case STATUS:return Arrays.asList("lights","doors","climate");
            case GEAR:return Arrays.asList(CURRENT_GEAR_SIGNAL,"gear.recommended","gear.mode","gear.reverse");
            default:return Collections.<String>emptyList();
        }
    }

    private static String drivingSignal(int kind){
        switch(kind){
            case RSI_REL_BOOST:return "rsi.engine.relativePressure";
            case RSI_MAX_BOOST:return "rsi.engine.maxPressure";
            case RSI_POWER:return "rsi.engine.power";
            case RSI_ABS_BOOST:return "rsi.engine.absolutePressure";
            case ESP_UNDERSTEER:return "dsi.esp.understeer";
            case ESP_OVERSTEER:return "dsi.esp.oversteer";
            case REAL_SPEED:return "dsi.vehicleSpeed";
            case CLUSTER_SPEED:return "dsi.clusterSpeed";
            default:return null;
        }
    }

    // ---- text pages ----------------------------------------------------------------------------------------------------
    static Double percentage(Map<?,?> feed,String id){
        Double value=number(feed,id);
        return value!=null&&"percent".equals(field(feed,id+".unit"))&&value>=0&&value<=100?value:null;
    }
    /** Ordered label/value rows; a row value of "--" means unavailable. */
    static final class Text {
        final List<String[]> rows=new ArrayList<String[]>();final boolean anyData;
        Text(boolean anyData){this.anyData=anyData;}
        void row(String label,String value){rows.add(new String[]{label,value});}
        String get(String label){for(String[] r:rows)if(r[0].equals(label))return r[1];return null;}
    }
    private static Map<String,String> pairs(String raw){
        Map<String,String> out=new LinkedHashMap<String,String>();
        if(raw==null)return out;
        for(String part:raw.split(";")){int i=part.indexOf('=');if(i>0)out.put(part.substring(0,i),part.substring(i+1));}
        return out;
    }

    // Gear
    static String modeLetter(String mode){
        if(mode==null)return null;
        String p=mode.startsWith("position_")?mode.substring(9):mode;
        if(p.equals("M_tap")||p.startsWith("M"))return "M";
        return p.isEmpty()?null:p;
    }
    private static Integer gearNumber(Double v){
        return v==null||v<1||v>10||v!=Math.rint(v)?null:v.intValue();
    }
    static Integer currentGear(Map<?,?> feed){
        return gearNumber(number(feed,CURRENT_GEAR_SIGNAL));
    }
    private static final BiFunction<String,String,String> ENGLISH=(key,value)->value;

    static Text gear(Map<?,?> feed){return gear(feed,ENGLISH);}
    private static Text gear(Map<?,?> feed,BiFunction<String,String,String> text){
        String mode=modeLetter(usable(feed,"gear.mode")),reverse=usable(feed,"gear.reverse");
        Integer current=currentGear(feed);
        Integer recommended=gearNumber(freshNumber(feed,"gear.recommended","-"));
        if("active".equals(reverse))mode="R";
        Text t=new Text(mode!=null||current!=null||recommended!=null||reverse!=null);
        t.row(text.apply("tile.vehicle.mode","Mode"),mode==null?"--":mode);t.row(text.apply("tile.page.gear","Gear"),current==null?"--":current.toString());
        // Advice needs two current readings. The Gear row can still show the last known gear.
        boolean showShift=recommended!=null&&current!=null&&"VALID".equals(field(feed,CURRENT_GEAR_SIGNAL+".state"))&&!recommended.equals(current);
        t.row(text.apply("tile.vehicle.shift","Shift"),showShift?"→ "+recommended:"");
        t.row(text.apply("tile.vehicle.reverse","Reverse"),reverse==null?"--":reverse.equals("active")?text.apply("tile.vehicle.on","on"):text.apply("tile.vehicle.off","off"));
        return t;
    }

    // Vehicle status
    private static final String[][] LIGHTS={{"drivingLightFront","Front light"},{"drivingLightRear","Rear light"},{"highBeamFront","High beam"},{"fogLightFront","Front fog"},{"fogLightRear","Rear fog"},{"turnIndicatorLeft","Indicator L"},{"turnIndicatorRight","Indicator R"}};
    private static final String[][] DOORS={{"FrontLeft","front left"},{"FrontRight","front right"},{"RearLeft","rear left"},{"RearRight","rear right"},{"Trunk","trunk"},{"FrontHood","bonnet"}};
    private static final String[][] ZONES={{"frontRowLeftSide","FL"},{"frontRowRightSide","FR"},{"frontRowFullRow","F"},{"rearRow1FullRow","R"},{"rearRow1LeftSide","RL"},{"rearRow1RightSide","RR"}};
    private static String label(String[][] table,String key){for(String[] e:table)if(e[0].equals(key))return e[1];return key;}
    static Text status(Map<?,?> feed){return status(feed,ENGLISH);}
    private static Text status(Map<?,?> feed,BiFunction<String,String,String> text){
        String l=usable(feed,"lights"),d=usable(feed,"doors"),c=usable(feed,"climate");
        Text t=new Text(l!=null||d!=null||c!=null);
        if(l==null)t.row(text.apply("tile.vehicle.lights","Lights"),"--");
        else{
            List<String> on=new ArrayList<String>();Map<String,String> m=pairs(l);
            for(String[] e:LIGHTS)if("on".equals(m.get(e[0])))on.add(text.apply("tile.vehicle.light."+e[0],e[1]));
            t.row(text.apply("tile.vehicle.lights","Lights"),on.isEmpty()?text.apply("tile.vehicle.off","off"):join(on));
        }
        if(d==null)t.row(text.apply("tile.vehicle.doors","Doors"),"--");
        else{
            List<String> open=new ArrayList<String>();
            for(Map.Entry<String,String> e:pairs(d).entrySet())if(!e.getValue().equals("closed"))open.add(text.apply("tile.vehicle.door."+e.getKey(),label(DOORS,e.getKey()))+(e.getValue().equals("opened")?"":" "+e.getValue()));
            t.row(text.apply("tile.vehicle.doors","Doors"),open.isEmpty()?text.apply("tile.vehicle.door.closed","closed"):text.apply("tile.vehicle.door.open","open:")+" "+join(open));
        }
        // RSI exposes only comfort-open control switches for windows, no position or state indication.
        t.row(text.apply("tile.vehicle.windows","Windows"),"--");
        if(c==null)t.row(text.apply("tile.vehicle.climate","Climate"),"--");
        else{
            List<String> zones=new ArrayList<String>();
            for(Map.Entry<String,String> e:pairs(c).entrySet())try{zones.add(text.apply("tile.vehicle.zone."+e.getKey(),label(ZONES,e.getKey()))+" "+fixed(Double.parseDouble(e.getValue()),0)+"%");}catch(NumberFormatException ignored){}
            t.row(text.apply("tile.vehicle.climate","Climate"),zones.isEmpty()?"--":join(zones));
        }
        return t;
    }
    private static String join(List<String> parts){StringBuilder b=new StringBuilder();for(String p:parts){if(b.length()>0)b.append(", ");b.append(p);}return b.toString();}

    static Text text(Map<?,?> feed,int kind){return text(feed,kind,ENGLISH);}
    static Text text(Map<?,?> feed,int kind,BiFunction<String,String,String> text){
        switch(kind){
            case ESP_UNDERSTEER:
            case ESP_OVERSTEER:{
                Double value=freshNumber(feed,drivingSignal(kind),"raw");
                Text result=new Text(value!=null);
                result.row(text.apply("tile.vehicle.raw","Raw indication"),value==null?"--":fixed(value,3));
                return result;
            }
            case RECUPERATION:{
                Double v=number(feed,"recuperation");boolean valid=v!=null&&"-".equals(field(feed,"recuperation.unit"))&&v>=0&&v<=5&&v==Math.rint(v);
                Text t=new Text(valid);t.row(text.apply("tile.vehicle.level","Level"),!valid?"--":v==0?text.apply("tile.vehicle.notDisplayed","Not displayed"):Integer.toString(v.intValue()));return t;
            }
            case STATUS:return status(feed,text);
            case GEAR:return gear(feed,text);
            default:throw new IllegalArgumentException("Text kind "+kind);
        }
    }
}
