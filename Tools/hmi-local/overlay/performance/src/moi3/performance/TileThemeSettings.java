package moi3.performance;

import java.io.*;
import java.nio.file.*;
import java.util.List;
import java.util.Properties;

/** Persistent presentation settings used only by HMI+ authored tile pages. */
final class TileThemeSettings {
    static final String[] DIAL_LABELS=labels();
    static final String[] DIAL_FACE_LABELS=DialFace.labels();
    static final String DEFAULT_THEME="hmi";
    static final String[] BACKGROUND_LABELS=TileBackgrounds.labels();
    /** Keep the existing stored colour IDs when appending choices. */
    static final String[] NEEDLE_LABELS={"Orange","Red","White","Blue","Cupra","Ambient","Drive profile"};
    static final int[] NEEDLE_COLORS={0xFFF76120,
        0xFFFF140A,0xFFFFFFFF,0xFF2E8BFF,0xFFB87333};
    static final int AMBIENT_NEEDLE=6;
    static final int DRIVE_PROFILE_NEEDLE=7;
    static final int DEFAULT_NEEDLE=2;
    static final String[] TICK_LABELS={"Standard","Fine","Minimal"};
    private static String dialId=DEFAULT_THEME;
    private static DialFace dialFace=DialFace.BLANK;
    private static int background=1;
    private static boolean showValues=true;
    private static boolean showMinMax=true;
    private static boolean hideTitles;
    private static boolean customNeedle;
    private static int needle,ticks;
    /** Tile theme: the optional alternative tile look. Standard is the default and draws exactly the original pages. */
    static final int THEME_STANDARD=0,THEME_RING=1,THEME_BARS=2;
    static final String[] THEME_KEYS={"standard","ring","bars"};
    static final String[] THEME_LABELS={"Standard","Ring","Bar"};
    private static int tileTheme;
    /** State colours of Ring and Bars: Traffic light is the default; Accent draws "in range" in the pointer colour. */
    static final int STATES_TRAFFIC=0,STATES_ACCENT=1;
    static final String[] STATES_KEYS={"traffic","accent"};
    static final String[] STATES_LABELS={"Traffic light","Accent"};
    private static int stateColors;
    static final int[] SCOPE_WINDOWS={10,30,60,120};
    private static String scopeFirst=SignalScopePage.DEFAULT_FIRST,scopeSecond=SignalScopePage.DEFAULT_SECOND;
    private static int scopeWindow=1;
    private static boolean shiftUsesClusterSpeed,launchUsesClusterSpeed;
    private static boolean powerInHorsepower;
    static final int[] PICTURE_SECONDS={5,10,15,30,60};
    private static int pictureDuration=2;
    private static String pausedPicture="";
    /** Pages added after the first release that start hidden: the extra launch timer segments. */
    private static final long LATER_HIDDEN_PAGES=(1L<<LaunchTimer.PAGE_0_60)|(1L<<LaunchTimer.PAGE_80_120);
    private static final long DEFAULT_HIDDEN_PAGES=(1L<<9)|(1L<<VehicleReadings.RSI_REL_BOOST)
        |(1L<<VehicleReadings.RSI_ABS_BOOST)|(1L<<VehicleReadings.CAR_TORQUE)|LATER_HIDDEN_PAGES;
    private static long revision, hiddenPages, defaultedPages=LATER_HIDDEN_PAGES;
    private static boolean loaded;
    private TileThemeSettings(){}

    /** Index of the current theme among the loaded themes. */
    static synchronized int dial(){load();return ThemeRegistry.indexOf(dialId());}
    /** Current theme id; an id that is not loaded resolves to hmi without touching the stored choice. */
    static synchronized String dialId(){load();return ThemeRegistry.resolve(dialId);}
    static synchronized String theme(){return dialId();}
    static synchronized DialFace dialFace(){load();return dialFace;}
    static synchronized int background(){load();return background;}
    static synchronized long revision(){load();return revision;}
    static synchronized String dialLabel(){return ThemeRegistry.label(dialId());}
    static synchronized String backgroundLabel(){return TileBackgrounds.LABELS[background()];}
    static synchronized boolean showValues(){load();return showValues;}
    static synchronized boolean showMinMax(){load();return showMinMax;}
    static synchronized boolean hideTitles(){load();return hideTitles;}
    static synchronized long hiddenPages(){load();return hiddenPages;}
    static synchronized boolean pageVisible(int kind){load();return (hiddenPages & (1L << kind))==0;}
    static synchronized void togglePage(int kind){load();hiddenPages ^= 1L << kind;save();}
    static synchronized int needle(){load();return needle;}
    static synchronized int selectedNeedle(){load();return customNeedle?needle:0;}
    static synchronized int ticks(){load();return ticks;}
    /** The chosen tile theme (THEME_*); anything unknown reads as Standard. */
    static synchronized int tileTheme(){load();return tileTheme;}
    static synchronized void setTileTheme(int value){load();if(value>=0&&value<THEME_KEYS.length&&tileTheme!=value){tileTheme=value;save();}}
    /** The chosen state colours (STATES_*); anything unknown reads as Traffic light. */
    static synchronized int stateColors(){load();return stateColors;}
    static synchronized void setStateColors(int value){load();if(value>=0&&value<STATES_KEYS.length&&stateColors!=value){stateColors=value;save();}}
    static synchronized String showValuesLabel(){return showValues()?"On":"Off";}
    static synchronized String needleLabel(){return NEEDLE_LABELS[needle()-1];}
    static synchronized String ticksLabel(){return TICK_LABELS[ticks()];}
    static synchronized void toggleValues(){load();showValues=!showValues;save();}
    static synchronized void nextNeedle(){load();needle=needle%NEEDLE_LABELS.length+1;customNeedle=true;save();}
    static synchronized void nextTicks(){load();ticks=(ticks+1)%TICK_LABELS.length;save();}
    static synchronized void nextDial(){load();dialId=ThemeRegistry.next(dialId());save();}
    static synchronized void nextBackground(){load();background=TileBackgrounds.idAt((TileBackgrounds.indexOf(background)+1)%BACKGROUND_LABELS.length);save();}
    /** Native selectors commit the selected value; opening or dismissing a dropdown never changes a preference. */
    static synchronized void setDial(int index){load();List<String> ids=ThemeRegistry.ids();if(index<0||index>=ids.size())return;String id=ids.get(index);if(!id.equals(dialId)){dialId=id;save();}}
    static synchronized void setDialFace(int index){
        load();
        DialFace[] faces=DialFace.values();
        if(index>=0&&index<faces.length&&dialFace!=faces[index]){dialFace=faces[index];save();}
    }
    static synchronized void setBackground(int value){load();if(TileBackgrounds.isAvailable(value)&&background!=value){background=value;save();}}
    static synchronized void setShowValues(boolean value){load();if(showValues!=value){showValues=value;save();}}
    static synchronized void setShowMinMax(boolean value){load();if(showMinMax!=value){showMinMax=value;save();}}
    static synchronized void setHideTitles(boolean value){load();if(hideTitles!=value){hideTitles=value;save();}}
    static synchronized void setNeedle(int value){load();if(value>=1&&value<=NEEDLE_LABELS.length&&(needle!=value||!customNeedle)){needle=value;customNeedle=true;save();}}
    static synchronized void setTicks(int value){load();if(value>=0&&value<TICK_LABELS.length&&ticks!=value){ticks=value;save();}}
    static synchronized int shiftSpeedKind(){
        load();
        return shiftUsesClusterSpeed?VehicleReadings.CLUSTER_SPEED:VehicleReadings.REAL_SPEED;
    }
    static synchronized void setShiftSpeedSource(int index){
        load();
        if(index<0||index>1||shiftUsesClusterSpeed==(index==1))return;
        shiftUsesClusterSpeed=index==1;
        save();
    }
    static synchronized int launchSpeedKind(){
        load();
        return launchUsesClusterSpeed?VehicleReadings.CLUSTER_SPEED:VehicleReadings.REAL_SPEED;
    }
    static synchronized void setLaunchSpeedSource(int index){
        load();
        if(index<0||index>1||launchUsesClusterSpeed==(index==1))return;
        launchUsesClusterSpeed=index==1;
        LaunchTimer.cancelInProgress();
        save();
    }
    static synchronized boolean powerInHorsepower(){load();return powerInHorsepower;}
    static synchronized void setPowerUnit(int index){
        load();
        if(index<0||index>1||powerInHorsepower==(index==1))return;
        powerInHorsepower=index==1;
        save();
    }
    static synchronized String scopeSignal(boolean first){load();return first?scopeFirst:scopeSecond;}
    static synchronized int scopeWindow(){load();return scopeWindow;}
    static synchronized void setScopeSignal(boolean first,String id){
        load();
        if(SignalScopePage.signalIndex(id)<0||id.equals(first?scopeFirst:scopeSecond))return;
        if(first){
            if(id.equals(scopeSecond))scopeSecond=scopeFirst;
            scopeFirst=id;
        }else{
            if(id.equals(scopeFirst))scopeFirst=scopeSecond;
            scopeSecond=id;
        }
        save();
    }
    static synchronized void setScopeWindow(int index){
        load();
        if(index>=0&&index<SCOPE_WINDOWS.length&&index!=scopeWindow){scopeWindow=index;save();}
    }
    static synchronized String pausedPicture(){load();return pausedPicture;}
    static synchronized void setPausedPicture(String id){
        load();if(!id.equals(pausedPicture)){pausedPicture=id;save();}
    }
    static synchronized int pictureDuration(){load();return pictureDuration;}
    static synchronized int pictureSeconds(){return PICTURE_SECONDS[pictureDuration()];}
    static synchronized void setPictureDuration(int index){
        load();if(index>=0&&index<PICTURE_SECONDS.length&&index!=pictureDuration){pictureDuration=index;save();}
    }
    static synchronized boolean reset(){
        try{Files.deleteIfExists(file());}
        catch(IOException failure){System.err.println("[TILE THEME] Reset failed: "+failure);return false;}
        dialId=DEFAULT_THEME;dialFace=DialFace.BLANK;background=1;
        showValues=true;showMinMax=true;hideTitles=false;customNeedle=false;
        needle=DEFAULT_NEEDLE;ticks=0;tileTheme=THEME_STANDARD;stateColors=STATES_TRAFFIC;hiddenPages=DEFAULT_HIDDEN_PAGES;defaultedPages=LATER_HIDDEN_PAGES;
        scopeFirst=SignalScopePage.DEFAULT_FIRST;scopeSecond=SignalScopePage.DEFAULT_SECOND;scopeWindow=1;
        pictureDuration=2;pausedPicture="";shiftUsesClusterSpeed=false;launchUsesClusterSpeed=false;loaded=true;revision++;
        powerInHorsepower=false;
        LaunchTimer.cancelInProgress();
        return true;
    }
    /** The stored choice is always an explicit, available background. */
    static synchronized int effectiveBackground(){load();return background;}

    private static Path file(){
        String explicit=System.getProperty("moi3.tile.theme.file","");
        if(!explicit.isEmpty())return Paths.get(explicit);
        if(Boolean.getBoolean("moi3.oncar"))return Paths.get("/vw/moi3-hmi-trial/tile-theme.properties");
        return Paths.get(System.getProperty("moi3.local.root","")+"/tmp/tile-theme.properties");
    }
    private static void load(){
        if(loaded)return;loaded=true;Properties p=new Properties();Path path=file();
        boolean existing=Files.isRegularFile(path);
        if(existing)try(InputStream in=Files.newInputStream(path)){p.load(in);}catch(IOException error){System.err.println("[TILE THEME] Read failed: "+error);}
        try{hiddenPages=Long.parseLong(p.getProperty("hiddenPages",existing?"0":Long.toString(DEFAULT_HIDDEN_PAGES)));}
        catch(NumberFormatException invalid){hiddenPages=0;}
        // Saved settings predate these pages: hide each of them once, then the user's choice stands.
        long applied=0;
        try{applied=Long.parseLong(p.getProperty("defaultedPages","0"));}catch(NumberFormatException invalid){applied=0;}
        defaultedPages=applied|LATER_HIDDEN_PAGES;
        boolean defaulted=existing&&(LATER_HIDDEN_PAGES&~applied)!=0;
        if(defaulted)hiddenPages|=LATER_HIDDEN_PAGES&~applied;
        String id=p.getProperty("dialThemeId"),legacy=p.getProperty("dialTheme"),mapped;boolean migrate=false;
        if(id!=null){
            mapped=known(id);
            if(mapped==null)mapped=id;                       // unknown or not-loaded id: kept as stored, shown as hmi
            else migrate=!mapped.equals(id);
        }else if(legacy!=null){
            migrate=true;mapped=known(legacy);
            if(mapped==null){int index=parse(legacy,3);mapped=index==0?"hmi":"oem";}
        }else mapped=DEFAULT_THEME;
        id=mapped;
        dialId=id;background=parse(p.getProperty("backgroundTheme"),TileBackgrounds.LABELS.length);
        dialFace=DialFace.fromId(p.getProperty("dialFace"));
        if(!TileBackgrounds.isAvailable(background)){background=1;migrate=true;}
        showValues=!"false".equals(p.getProperty("showDialValues"));showMinMax=!"false".equals(p.getProperty("showGaugeMinMax"));needle=parse(p.getProperty("needleColor"),NEEDLE_LABELS.length+1);ticks=parse(p.getProperty("tickMode"),TICK_LABELS.length);
        boolean obsoletePointer=p.containsKey("pointerType");
        tileTheme=themeFromKey(p.getProperty("tileTheme"));
        stateColors=statesFromKey(p.getProperty("stateColors"));
        hideTitles=Boolean.parseBoolean(p.getProperty("hideTileTitles"));
        shiftUsesClusterSpeed="cluster".equals(p.getProperty("shift.speedSource"));
        launchUsesClusterSpeed="cluster".equals(p.getProperty("launch.speedSource"));
        powerInHorsepower="hp".equals(p.getProperty("power.unit"));
        String first = p.getProperty("scope.first", SignalScopePage.DEFAULT_FIRST);
        String second = p.getProperty("scope.second", SignalScopePage.DEFAULT_SECOND);
        if (SignalScopePage.signalIndex(first) < 0) {
            first = second.equals(SignalScopePage.DEFAULT_FIRST)
                ? SignalScopePage.DEFAULT_SECOND : SignalScopePage.DEFAULT_FIRST;
        }
        if (SignalScopePage.signalIndex(second) < 0 || first.equals(second)) {
            second = first.equals(SignalScopePage.DEFAULT_SECOND)
                ? SignalScopePage.DEFAULT_FIRST : SignalScopePage.DEFAULT_SECOND;
        }
        scopeFirst = first;
        scopeSecond = second;
        String seconds=p.getProperty("scope.seconds");
        for(int i=0;i<SCOPE_WINDOWS.length;i++)if(Integer.toString(SCOPE_WINDOWS[i]).equals(seconds))scopeWindow=i;
        for(int i=0;i<PICTURE_SECONDS.length;i++)
            if(Integer.toString(PICTURE_SECONDS[i]).equals(p.getProperty("picture.seconds")))pictureDuration=i;
        String oldFixed=Boolean.parseBoolean(p.getProperty("picture.fixed"))?p.getProperty("picture.photo",""):"";
        pausedPicture=p.getProperty("picture.pausedPhoto",oldFixed);
        customNeedle=needle>0;
        if(needle==0){needle=DEFAULT_NEEDLE;if("0".equals(p.getProperty("needleColor")))migrate=true;}
        if(migrate||defaulted||obsoletePointer){write();System.err.println("[TILE THEME] Migrated presentation settings");}
    }
    /** Maps current and legacy theme names onto current ids; null when the name is not a known legacy name. */
    private static String known(String name){
        if(name.equals("hmi-plus"))return "hmi";
        if(name.equals("performance")||name.equals("offroad"))return "oem";
        return name.equals("hmi")||name.equals("oem")||ThemeRegistry.has(name)?name:null;
    }
    private static String[] labels(){List<String> ids=ThemeRegistry.ids();String[] result=new String[ids.size()];for(int i=0;i<result.length;i++)result[i]=ThemeRegistry.label(ids.get(i));return result;}
    /** Stored key to theme; a missing, empty or unknown key is Standard. */
    static int themeFromKey(String key){
        if(key!=null)for(int i=1;i<THEME_KEYS.length;i++)if(THEME_KEYS[i].equals(key.trim().toLowerCase(java.util.Locale.ROOT)))return i;
        return THEME_STANDARD;
    }
    /** Stored key to state colours; a missing, empty or unknown key is Traffic light. */
    static int statesFromKey(String key){
        if(key!=null)for(int i=1;i<STATES_KEYS.length;i++)if(STATES_KEYS[i].equals(key.trim().toLowerCase(java.util.Locale.ROOT)))return i;
        return STATES_TRAFFIC;
    }
    private static int parse(String value,int count){try{int result=Integer.parseInt(value);return result>=0&&result<count?result:0;}catch(RuntimeException invalid){return 0;}}
    private static void save(){revision++;write();}
    private static void write(){
        Path path=file(),parent=path.getParent();Properties p=new Properties();p.setProperty("schema","4");p.setProperty("dialThemeId",dialId);p.setProperty("backgroundTheme",String.valueOf(background));
        p.setProperty("showDialValues",String.valueOf(showValues));p.setProperty("tickMode",String.valueOf(ticks));
        if(customNeedle)p.setProperty("needleColor",String.valueOf(needle));
        if(tileTheme!=THEME_STANDARD)p.setProperty("tileTheme",THEME_KEYS[tileTheme]);   // the default leaves the file as it was
        if(stateColors!=STATES_TRAFFIC)p.setProperty("stateColors",STATES_KEYS[stateColors]);   // the default leaves the file as it was
        p.setProperty("dialFace",dialFace.id);
        p.setProperty("showGaugeMinMax",String.valueOf(showMinMax));
        p.setProperty("hideTileTitles",Boolean.toString(hideTitles));
        p.setProperty("hiddenPages",Long.toString(hiddenPages));
        p.setProperty("shift.speedSource",shiftUsesClusterSpeed?"cluster":"real");
        p.setProperty("launch.speedSource",launchUsesClusterSpeed?"cluster":"real");
        p.setProperty("power.unit",powerInHorsepower?"hp":"kW");
        p.setProperty("defaultedPages",Long.toString(defaultedPages));
        p.setProperty("scope.first",scopeFirst);p.setProperty("scope.second",scopeSecond);
        p.setProperty("scope.seconds",Integer.toString(SCOPE_WINDOWS[scopeWindow]));
        p.setProperty("picture.seconds",Integer.toString(PICTURE_SECONDS[pictureDuration]));
        if(!pausedPicture.isEmpty())p.setProperty("picture.pausedPhoto",pausedPicture);
        try{
            if(parent!=null)Files.createDirectories(parent);Path temporary=path.resolveSibling(path.getFileName()+".new");
            try(OutputStream out=Files.newOutputStream(temporary)){p.store(out,"HMI+ custom tile presentation");}
            try{Files.move(temporary,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException unsupported){Files.move(temporary,path,StandardCopyOption.REPLACE_EXISTING);}
        }catch(IOException error){System.err.println("[TILE THEME] Write failed: "+error);}
    }
}
