package moi3.performance;

import java.io.*;
import java.util.*;

/**
 * Loaded themes plus the gauge table. A theme is a folder themes/&lt;id&gt;/theme.properties listed by
 * themes/index.txt (lines "id TAB label"); it holds every dial value (see {@link ThemeStyle}). Dials are drawn
 * as vectors from these values, so there is no per-theme artwork. A theme without a readable file is rejected.
 */
final class ThemeRegistry {
    /** Gauge kinds drawn as dials. Kinds 0, 2 and 6 are text-only and have no dial. */
    static final int[] GAUGES={1,3,4,5,7,8,9,10,11,12,13,14,15,20,21,22,24,25,26,27,28,29,30,33,VehicleReadings.ENGINE_SPEED,37,38,39,40,VehicleReadings.INSTANT_CONSUMPTION};
    static final int G_METER=8;
    private static final String[] NAMES={"voltage","gearbox_temp","coolant_temp","oil_temp","boost","gmeter","power","altitude","steering","compass","soc","electric","yaw","wheel_angle","brake_pressure","accelerator","outside_temp","drive_torque","generator_load",
        "rsi_relative_boost","rsi_max_boost","rsi_engine_power","rsi_absolute_boost","real_speed","engine_speed",
        "short_consumption_primary","short_consumption_secondary","long_consumption_primary","long_consumption_secondary","instant_consumption"};
    private static final List<String> IDS=new ArrayList<String>();
    private static final Map<String,String> LABELS=new HashMap<String,String>();
    private static final Map<String,ThemeStyle> STYLES=new HashMap<String,ThemeStyle>();

    static{load();}

    private ThemeRegistry(){}

    /** Gauge name used in keys and icon names, null for kinds without a dial. */
    static String gauge(int kind){
        if(kind==VehicleReadings.CAR_TORQUE)kind=VehicleReadings.TORQUE;
        if(kind==VehicleReadings.CLUSTER_SPEED)kind=VehicleReadings.REAL_SPEED;
        for(int i=0;i<GAUGES.length;i++)if(GAUGES[i]==kind)return NAMES[i];
        return null;
    }
    static boolean gmeter(int kind){return kind==G_METER;}
    static int scaleStart(int kind){return kind==11||kind==15||kind==20?-54:kind==12?0:225;}
    static int scaleEnd(int kind){return kind==11||kind==15||kind==20?54:kind==12?360:495;}
    /** Instruments pointerIdx: G-meter shows its four pointers, scalar dials hide the idle slot. */
    static int pointerIdx(int kind){return gmeter(kind)?0:1;}
    static int mode(int kind){return gmeter(kind)?1:0;}

    /** Parses index.txt lines into {id,label}; blank lines and '#' comments are skipped, a missing label defaults to the upper-cased id. */
    static List<String[]> parseIndex(String text){
        List<String[]> result=new ArrayList<String[]>();
        for(String line:text.split("\r?\n")){
            if(line.trim().isEmpty()||line.startsWith("#"))continue;
            int tab=line.indexOf('\t');String id=(tab<0?line:line.substring(0,tab)).trim(),label=tab<0?"":line.substring(tab+1).trim();
            if(!id.isEmpty())result.add(new String[]{id,label.isEmpty()?id.toUpperCase(Locale.ROOT):label});
        }
        return result;
    }

    private static String read(String path){
        try(InputStream stream=ThemeRegistry.class.getResourceAsStream(path)){
            if(stream==null)return null;
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int count;
            while((count=stream.read(buffer))>0)out.write(buffer,0,count);
            return out.toString("UTF-8");
        }catch(IOException unreadable){return null;}
    }

    private static void load(){
        String index=read("themes/index.txt");
        if(index==null){System.err.println("[TILE THEME] ERROR: themes/index.txt missing");return;}
        for(String[] entry:parseIndex(index)){
            String id=entry[0];if(IDS.contains(id))continue;
            String text=read("themes/"+id+"/theme.properties");
            if(text==null){System.err.println("[TILE THEME] theme '"+id+"' rejected: theme.properties missing");continue;}
            STYLES.put(id,ThemeStyle.parse(text));IDS.add(id);LABELS.put(id,entry[1]);
        }
        if(IDS.isEmpty())System.err.println("[TILE THEME] ERROR: no theme loaded; dial tiles stay blank but the app keeps running");
        else System.err.println("[TILE THEME] themes loaded: "+IDS);
        logValidation();
    }

    static List<String> ids(){return Collections.unmodifiableList(IDS);}
    static int count(){return IDS.size();}
    static String label(String id){String label=LABELS.get(id);return label==null?id.toUpperCase(Locale.ROOT):label;}
    static boolean has(String id){return IDS.contains(id);}
    static int indexOf(String id){int i=IDS.indexOf(id);return i<0?0:i;}
    /** Unknown or unloaded ids resolve to hmi. */
    static String resolve(String id){return has(id)?id:"hmi";}
    static String next(String id){return IDS.isEmpty()?"hmi":IDS.get((indexOf(id)+1)%IDS.size());}
    /** Style of a loaded theme; unknown ids resolve to hmi. Null only when nothing loaded. */
    static ThemeStyle style(String id){return STYLES.get(resolve(id));}

    /** One message per problem; empty when hmi exists and every loaded theme defines a design size. */
    static List<String> validate(){
        List<String> problems=new ArrayList<String>();
        if(!has("hmi"))problems.add("theme 'hmi' is not loaded");
        for(String id:IDS)if(!STYLES.get(id).has("design.size"))problems.add(id+": design.size missing");
        for(int kind:GAUGES)if(gauge(kind)==null)problems.add("gauge "+kind+": no name");
        return problems;
    }

    static void logValidation(){
        List<String> problems=validate();
        if(problems.isEmpty())System.err.println("[TILE THEME] registry ok: "+GAUGES.length+" gauges x "+count()+" themes");
        else for(String problem:problems)System.err.println("[TILE THEME] registry ERROR: "+problem);
    }
}
