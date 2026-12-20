package moi3.performance;

import java.util.Map;

/** Observed session extrema on the same axes and units as the visible gauges. */
final class GaugeExtrema {
    private GaugeExtrema(){}
    static double[] fractions(Map<?,?> feed,String gauge){
        String id="voltage".equals(gauge)?VehicleReadings.voltageSignal(feed):"gearbox_temp".equals(gauge)?"gearbox":"oil_temp".equals(gauge)?"oil":
            "coolant_temp".equals(gauge)?"coolant":"boost".equals(gauge)?"sport.pressure":"power".equals(gauge)?"sport.power":
            "outside_temp".equals(gauge)?"outside.temperature":"drive_torque".equals(gauge)?VehicleReadings.torqueSignal(feed):"generator_load".equals(gauge)?"generator.load":"steering".equals(gauge)?"steeringWheelAngle":"wheel_angle".equals(gauge)?"frontWheelAngle":"brake_pressure".equals(gauge)?"brakePressure":"accelerator".equals(gauge)?"acceleratorPosition":"soc".equals(gauge)?"soc":"electric".equals(gauge)?"elec":"yaw".equals(gauge)?"yaw":null;
        // Compass/ring altitude have no scalar axis; component extrema cannot describe a G-meter magnitude.
        if(id==null||VehicleReadings.usable(feed,id)==null||((gauge.equals("drive_torque")||gauge.equals("generator_load"))&&!"VALID".equals(field(feed,id+".state"))))return new double[]{Double.NaN,Double.NaN};
        if("voltage".equals(gauge)&&!VehicleReadings.dial(feed,1).valid)return new double[]{Double.NaN,Double.NaN};
        return new double[]{fraction(feed,id,gauge,"minimum"),fraction(feed,id,gauge,"maximum")};
    }
    private static String field(Map<?,?> feed,String key){Object value=feed.get(key);return value instanceof String?(String)value:"";}
    private static double fraction(Map<?,?> feed,String id,String gauge,String bound){
        try{
            double value=Double.parseDouble(field(feed,id+"."+bound)),low=0,high=1;
            if(!Double.isFinite(value))return Double.NaN;
            String unit=field(feed,id+".unit");
            if(gauge.equals("outside_temp")){
                if(!unit.equals("C"))return Double.NaN;boolean f="F".equals(field(feed,"temperature.preference"));
                if(f)value=value*1.8+32;low=f?-58:-50;high=f?176:80;
            }else if(gauge.equals("drive_torque")){high=VehicleReadings.torqueAxis(id);low=-high;}
            else if(gauge.equals("generator_load")){if(!unit.equals("percent_estimated")||value<0||value>100)return Double.NaN;high=100;}
            else if(gauge.endsWith("_temp")){
                value=PerformanceValues.displayTemperature(feed,id,value);
                if(!Double.isFinite(value))return Double.NaN;
                double[] axis=PerformanceValues.fromFeed(feed,true).temperatureRange(id);low=axis[0];high=axis[1];
            }else if(gauge.equals("voltage")){
                if(!(unit.equals("V")||unit.equals("?")||unit.isEmpty()))return Double.NaN;high=16;
            }else if(gauge.equals("boost")){if(!unit.equals("bar"))return Double.NaN;high=3;}
            else if(gauge.equals("power")){if(!unit.equals("kW"))return Double.NaN;high=300;}
            else if(gauge.equals("steering")){if(!unit.equals("degree"))return Double.NaN;return Math.max(0,Math.min(1,(800-value)/1600));}
            else if(gauge.equals("wheel_angle")){if(!unit.equals("degree"))return Double.NaN;return Math.max(0,Math.min(1,(54-value)/108));}
            else if(gauge.equals("brake_pressure")){if(!unit.equals("bar")||value < -30||value > 276.6)return Double.NaN;high=300;}
            else if(gauge.equals("accelerator")){if(!unit.equals("percent")||value<0||value>101.6)return Double.NaN;high=100;}
            else if(gauge.equals("soc")){if(!unit.equals("percent")||value<0||value>100)return Double.NaN;high=100;}
            else if(gauge.equals("yaw")){if(!unit.equals("degree/s"))return Double.NaN;low=-60;high=60;}
            else if(gauge.equals("electric")){
                if(unit.equals("kW")){low=-60;high=120;}else if(unit.equals("kWh_per_100km")){low=-50;high=50;}else return Double.NaN;
            }
            return Math.max(0,Math.min(1,(value-low)/(high-low)));
        }catch(RuntimeException unavailable){return Double.NaN;}
    }
}
