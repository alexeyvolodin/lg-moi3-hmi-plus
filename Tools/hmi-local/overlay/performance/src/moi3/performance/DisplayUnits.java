package moi3.performance;

/** Local copy of the monitor display conversions; the tile runtime builds independently. */
final class DisplayUnits {
    // Mechanical horsepower, 550 ft·lbf/s (NIST SP 811, Appendix B).
    private static final double HORSEPOWER_PER_KILOWATT=1000/745.69987158227022;

    private DisplayUnits(){}
    static double horsepower(double kilowatts){return kilowatts*HORSEPOWER_PER_KILOWATT;}
    static String pressureUnit(String preference,String source){
        return "bar".equals(preference)||"psi".equals(preference)||"kPa".equals(preference)?preference:source;
    }
    static double pressure(double value,String source,String target){
        if(source.equals(target))return value;
        double bar="bar".equals(source)?value:"psi".equals(source)?value/14.5:"kPa".equals(source)?value/100:Double.NaN;
        if(!Double.isFinite(bar))return Double.NaN;
        return "bar".equals(target)?bar:"psi".equals(target)?bar*14.5:"kPa".equals(target)?bar*100:Double.NaN;
    }
    static String altitudeUnit(String preference,String source){
        return "km".equals(preference)?"m":"miles".equals(preference)?"ft":source;
    }
    static double altitude(double value,String source,String target){
        if(source.equals(target))return value;
        if("m".equals(source)&&"ft".equals(target))return value*3.280839895013123;
        if("ft".equals(source)&&"m".equals(target))return value/3.280839895013123;
        return Double.NaN;
    }
    static String speedUnit(String preference,String source){
        return "kmPerHour".equals(preference)?"km/h":"milesPerHour".equals(preference)?"mph":source;
    }
    static double speed(double value,String source,String target){
        if(source.equals(target))return value;
        if("km/h".equals(source)&&"mph".equals(target))return value/1.609344;
        if("mph".equals(source)&&"km/h".equals(target))return value*1.609344;
        return Double.NaN;
    }
}
