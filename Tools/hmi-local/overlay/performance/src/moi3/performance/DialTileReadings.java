package moi3.performance;

import java.util.Map;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Values shared by the native Sport and Offroad tile pages. */
final class DialTileReadings {
    static final int POWER_AXIS_MAX=300;
    final String text,unit;final double value,angle;final boolean valid;
    private DialTileReadings(String text,String unit,double value,double angle,boolean valid){this.text=text;this.unit=unit;this.value=value;this.angle=angle;this.valid=valid;}
    private static String field(Map<?,?> feed,String key){Object value=feed.get(key);return value instanceof String?(String)value:"";}
    private static double signal(Map<?,?> feed,String id,String unit){
        String state=field(feed,id+".state");
        if(!"1".equals(field(feed,"schema"))||!"HMI".equals(field(feed,"origin"))||!("VALID".equals(state)||"LAST KNOWN".equals(state))||
            !"true".equals(field(feed,id+".valid"))||!"true".equals(field(feed,id+".supported"))||!unit.equals(field(feed,id+".unit"))||
            Long.parseLong(field(feed,id+".count"))<1)throw new IllegalArgumentException("Unavailable");
        double result=Double.parseDouble(field(feed,id+".raw"));if(!Double.isFinite(result))throw new IllegalArgumentException("Nonfinite");return result;
    }
    /** Normalize the declared unit once. H40 ASLTargetSportHmi divides longitudinal DSI by 9.81. */
    static double gPerUnit(String unit){
        if("g".equals(unit))return 1;
        if("m/s^2".equals(unit))return 1/9.80665;
        throw new IllegalArgumentException("Unit");
    }
    private static long lastDiagnostic,lastSample;
    private static double peak=-1;private static String peakSample="";
    /** One bounded peak/raw/unit line per 5 s, including the reported sub-0.3 g issue. */
    private static void diagnose(Map<?,?> feed,double lateralG,double longitudinalG,double magnitude){
        long now=System.nanoTime()/1000000;if(lastSample!=0&&now-lastSample>2000)peak=-1;lastSample=now;
        if(magnitude>peak){peak=magnitude;peakSample="lateral raw="+field(feed,"accel.lateral.raw")+" "+field(feed,"accel.lateral.unit")+"->"+lateralG+" g longitudinal raw="+field(feed,"accel.longitudinal.raw")+" "+field(feed,"accel.longitudinal.unit")+"->"+longitudinalG+" g states="+field(feed,"accel.lateral.state")+"/"+field(feed,"accel.longitudinal.state")+" counts="+field(feed,"accel.lateral.count")+"/"+field(feed,"accel.longitudinal.count");}
        if(lastDiagnostic!=0&&now-lastDiagnostic<5000)return;lastDiagnostic=now;
        System.err.println("[GMETER] window peak="+peak+" g "+peakSample);peak=-1;
    }
    private static double acceleration(Map<?,?> feed,String id){String unit=field(feed,id+".unit");return signal(feed,id,unit)*gPerUnit(unit);}
    /** A signed channel using the same conversion as the combined G-meter. */
    static DialTileReadings accelerationAxis(Map<?,?> feed,String id){
        try{
            double value=acceleration(feed,id);
            return new DialTileReadings(accelerationText(value),"g",value,0,true);
        }catch(IllegalArgumentException unavailable){
            return new DialTileReadings("--","g",Double.NaN,0,false);
        }
    }
    private static String accelerationText(double value){
        return BigDecimal.valueOf(value).setScale(2,RoundingMode.HALF_UP).toPlainString();
    }
    static DialTileReadings read(Map<?,?> feed,int kind){
        return read(feed,kind,true);
    }
    static DialTileReadings read(Map<?,?> feed,int kind,boolean diagnostics){
        return read(feed,kind,diagnostics,false);
    }
    static DialTileReadings read(Map<?,?> feed,int kind,boolean diagnostics,boolean horsepower){
        String unit=kind==7?DisplayUnits.pressureUnit(field(feed,"pressure.preference"),"bar"):kind==8?"g":kind==9?(horsepower?"hp":"kW"):kind==10?DisplayUnits.altitudeUnit(field(feed,"distance.preference"),"m"):"°";
        try{
            double value,angle=0;
            switch(kind){
                case 7:{String source=field(feed,"sport.pressure.unit");if(!(source.equals("bar")||source.equals("psi")||source.equals("kPa")))throw new IllegalArgumentException("Unit");value=DisplayUnits.pressure(signal(feed,"sport.pressure",source),source,unit);break;}
                case 8:
                    double x=acceleration(feed,"accel.lateral"),y=acceleration(feed,"accel.longitudinal");
                    value=Math.hypot(x,y);if(diagnostics)diagnose(feed,x,y,value);angle=Math.toDegrees(Math.atan2(-x,y));break;
                case 9:
                    value=signal(feed,"sport.power","kW");
                    if(horsepower)value=DisplayUnits.horsepower(value);
                    break;
                case 10:
                    String altitudeUnit=field(feed,"altitude.unit");if(!(altitudeUnit.equals("m")||altitudeUnit.equals("ft")))throw new IllegalArgumentException("Unit");
                    value=DisplayUnits.altitude(signal(feed,"altitude",altitudeUnit),altitudeUnit,unit);break;
                case 11:value=signal(feed,"steeringWheelAngle","degree");break;
                case 12:value=signal(feed,"heading","degree");break;
                default:throw new IllegalArgumentException("Page");
            }
            int decimals=kind==7||kind==11?1:0;
            String text=kind==8?accelerationText(value):
                BigDecimal.valueOf(value).setScale(decimals,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
            return new DialTileReadings(text,unit,value,angle,true);
        }catch(RuntimeException unavailable){return new DialTileReadings("--",unit,Double.NaN,0,false);}
    }
    static double powerAxisMax(boolean horsepower){
        return horsepower?DisplayUnits.horsepower(POWER_AXIS_MAX):POWER_AXIS_MAX;
    }
    int dialValue(int kind){
        // Vehicle reports positive front-wheel angle for left lock; dial geometry uses positive right.
        double fraction=kind==7?value/DisplayUnits.pressure(3,"bar",unit):kind==8?value:kind==9?value/powerAxisMax("hp".equals(unit)):kind==11?(800-value)/1600:kind==12?value/360:0;
        return (int)Math.round(Math.max(0,Math.min(1,fraction))*1000);
    }
}
