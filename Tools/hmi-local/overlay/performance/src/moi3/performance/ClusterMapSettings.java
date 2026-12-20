package moi3.performance;

import static moi3.performance.TileText.text;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** All supported cluster.ini values. Saves desired settings; never controls AA. */
final class ClusterMapSettings {
    static final int BASE=100, STATUS=115, RESET=116, RESTART=119, COUNT=15, MAX_BYTES=1023;
    static final String[] KEYS={"features.hide_turn_card","features.content_safe_area","image.offset_x","image.offset_y",
        "image.margin_top","image.margin_bottom","image.margin_left","image.margin_right","image.preserve_aspect_ratio",
        "image.content_inset_top","image.content_inset_bottom","guard.stall_timeout_seconds","guard.restore_native_on_stop",
        "diagnostics.log_level","diagnostics.frame_dump_enabled"};
    private static final String[] LABELS={"hideTurnCard","safeArea","horizontal","vertical",
        "topMargin","bottomMargin","leftMargin","rightMargin","aspectRatio","topInset","bottomInset",
        "stallTimeout","restoreNative","logLevel","frameDumps"};
    private static final int[] MIN={0,0,-160,-120,0,0,0,0,0,0,0,2,0,0,0};
    private static final int[] MAX={1,1,160,120,479,479,1279,1279,1,240,240,120,1,2,1};
    private static final int[] DEFAULTS={1,1,0,-24,0,0,0,0,1,120,120,10,1,1,0};
    private static final String[] LOGS={"error","info","debug"};
    private static int[] values=DEFAULTS.clone(),phoneApplied=DEFAULTS.clone();
    private static boolean loaded;
    private static long revision;
    private static String message="maps.status.live";
    private static byte[] loadedFile;
    private ClusterMapSettings(){}

    // Keep the persisted aspect-ratio field/IDs compatible; it is no longer a UI option.
    static int[] kinds(){int[] result=new int[COUNT+4];result[0]=MapSourceSettings.CLUSTER;result[1]=CarplayTrialSettings.KIND;result[2]=RESTART;result[3]=STATUS;int at=4;for(int i=0;i<COUNT;i++)if(BASE+i!=108)result[at++]=BASE+i;result[at]=RESET;return result;}
    static boolean owns(int kind){return kind>=BASE&&kind<=RESET||kind==RESTART||kind==CarplayTrialSettings.KIND||MapSourceSettings.owns(kind);}
    static boolean enabled(int kind){return kind==CarplayTrialSettings.KIND?CarplayTrialSettings.enabled():!owns(kind)||MapSourceSettings.owns(kind)||kind==STATUS||MapSourceSettings.selected(MapSourceSettings.CLUSTER)==1;}
    static boolean isBoolean(int kind){return kind==100||kind==101||kind==108||kind==112||kind==114;}
    static String shortLabel(int kind){
        if(kind==CarplayTrialSettings.KIND)return CarplayTrialSettings.label();
        if(MapSourceSettings.owns(kind))return MapSourceSettings.label(kind);
        if(kind==RESTART)return text("maps.restartMap");
        if(kind==STATUS)return text("maps.apply");
        if(kind==RESET)return text("maps.reset");
        String key=kind==109?"topInsetShort":kind==110?"bottomInsetShort":LABELS[kind-BASE];
        String label=text("maps."+key);
        return kind==100||kind==101||kind==109||kind==110?TileText.format("maps.restartAA",label):label;
    }
    static String label(int kind){
        if(kind==RESTART||kind==CarplayTrialSettings.KIND||MapSourceSettings.owns(kind))return shortLabel(kind);
        if(kind==STATUS)return text("maps.cluster");
        String label=kind==RESET?text("maps.reset"):text("maps."+LABELS[kind-BASE]);
        return TileText.format("maps.clusterLabel",label);
    }
    static int count(int kind){return kind==CarplayTrialSettings.KIND||MapSourceSettings.owns(kind)?2:kind==STATUS||kind==RESTART?1:kind==RESET?2:MAX[kind-BASE]-MIN[kind-BASE]+1;}
    static synchronized int selected(int kind){load();return MapSourceSettings.owns(kind)?MapSourceSettings.selected(kind):kind>=STATUS?0:values[kind-BASE]-MIN[kind-BASE];}
    static synchronized boolean checked(int kind){load();return values[kind-BASE]!=0;}
    static String option(int kind,int index){
        if(index<0||index>=count(kind))throw new IllegalArgumentException("Invalid cluster option");
        if(kind==CarplayTrialSettings.KIND)return CarplayTrialSettings.option(index);
        if(MapSourceSettings.owns(kind))return MapSourceSettings.option(index);
        if(kind==RESTART)return text("maps.restart");
        if(kind==STATUS)return status();if(kind==RESET)return text(index==0?"maps.keepCurrent":"maps.restoreDefaults");
        if(kind==113)return text("maps.log."+LOGS[index]);if(isBoolean(kind))return text(index==0?"common.off":"common.on");
        int number=MIN[kind-BASE]+index;
        return number+(kind==111?" s":" px");
    }
    static synchronized String status(){load();return text(message); }
    static synchronized long revision(){load();return revision+CarplayTrialSettings.revision();}
    static synchronized void reload(){MapSourceSettings.reload();loaded=false;load();revision++;}
    static synchronized void select(int kind,int index){
        load();if(!owns(kind)||!enabled(kind)||kind==STATUS||index<0||index>=count(kind))return;
        if(kind==CarplayTrialSettings.KIND){CarplayTrialSettings.select(index);return;}
        if(kind==RESTART){
            Path parent=desired().toAbsolutePath().getParent(),temp=null;
            try{Files.createDirectories(parent);temp=Files.createTempFile(parent,".cluster-restart-",".tmp");
                try(FileOutputStream out=new FileOutputStream(temp.toFile())){out.write((Long.toHexString(System.nanoTime())+"\n").getBytes(StandardCharsets.US_ASCII));out.getFD().sync();}
                Files.move(temp,parent.resolve("cluster-map.restart"),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);message="maps.status.restartRequested";
            }catch(IOException failure){message="maps.status.restartFailed";System.err.println("[CLUSTER SETTINGS] "+failure);}
            finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
            revision++;return;
        }
        if(MapSourceSettings.owns(kind)){
            try{if(MapSourceSettings.select(kind,index)){message=MapSourceSettings.selected(MapSourceSettings.CLUSTER)==0?"maps.status.native":"maps.status.queued";revision++;}}
            catch(IOException failure){message=failure.getMessage()!=null&&failure.getMessage().startsWith("reopen settings")?"maps.status.reopen":"maps.status.saveFailed";revision++;}
            return;
        }
        int[] next=values.clone();if(kind==RESET){if(index!=1)return;next=DEFAULTS.clone();}else next[kind-BASE]=MIN[kind-BASE]+index;
        if(Arrays.equals(next,values))return;
        try{validate(next);save(next);
            values=next;message=phoneChange()?"maps.status.restartAA":"maps.status.queued";revision++;}
        catch(IOException failure){message=failure.getMessage()!=null&&failure.getMessage().startsWith("reopen settings")?"maps.status.reopen":"maps.status.saveFailed";revision++;System.err.println("[CLUSTER SETTINGS] "+failure);}
        catch(IllegalArgumentException invalid){message="maps.status.margins";revision++;}
    }
    static synchronized void toggle(int kind){if(isBoolean(kind))select(kind,checked(kind)?0:1);}
    private static boolean phoneChange(){return values[0]!=phoneApplied[0]||values[1]!=phoneApplied[1]||values[9]!=phoneApplied[9]||values[10]!=phoneApplied[10];}
    private static Path desired(){
        String explicit=System.getProperty("moi3.cluster.settings.file","");
        if(!explicit.isEmpty())return Paths.get(explicit);
        return Boolean.getBoolean("moi3.oncar")?Paths.get("/vw/moi3-hmi-trial/cluster-map.ini"):
            Paths.get(System.getProperty("moi3.local.root","")+"/tmp/cluster-map.ini");
    }
    private static Path source(){String explicit=System.getProperty("moi3.cluster.config.file","");
        return !explicit.isEmpty()?Paths.get(explicit):Boolean.getBoolean("moi3.oncar")?Paths.get("/vw/moi3-aa-cluster/cluster.ini"):null;}
    private static byte[] read(Path path)throws IOException{
        if(Files.isSymbolicLink(path))throw new IOException("symbolic settings file");
        try(InputStream in=Files.newInputStream(path)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] data=new byte[256];int n;
            while((n=in.read(data))!=-1){if(out.size()+n>MAX_BYTES)throw new IOException("settings file too large");out.write(data,0,n);}
            byte[] result=out.toByteArray();for(byte b:result)if(b==0)throw new IOException("invalid settings bytes");return result;
        }
    }
    private static void load(){
        if(loaded)return;loaded=true;values=DEFAULTS.clone();loadedFile=null;message="maps.status.live";
        Path path=desired();phoneApplied=DEFAULTS.clone();
        try{
            Path active=source(),applied=path.resolveSibling(path.getFileName()+".applied");
            if(active!=null&&Files.isReadable(active))phoneApplied=parse(new String(read(active),StandardCharsets.US_ASCII));
            else if(Files.isReadable(applied))phoneApplied=parse(new String(read(applied),StandardCharsets.US_ASCII));
        }catch(IOException|IllegalArgumentException unavailable){System.err.println("[CLUSTER SETTINGS] Applied baseline unavailable: "+unavailable);}
        try{
            if(Files.exists(path,LinkOption.NOFOLLOW_LINKS)){loadedFile=read(path);values=parse(new String(loadedFile,StandardCharsets.US_ASCII));}
            else{
                Path original=source(),applied=path.resolveSibling(path.getFileName()+".applied");
                if(original!=null&&Files.isReadable(original))values=parse(new String(read(original),StandardCharsets.US_ASCII));
                else if(Files.exists(applied,LinkOption.NOFOLLOW_LINKS))values=parse(new String(read(applied),StandardCharsets.US_ASCII));
            }
        }catch(IOException failure){message="Cannot read config";System.err.println("[CLUSTER SETTINGS] "+failure);}
        catch(IllegalArgumentException invalid){message="Invalid config - reset needed";System.err.println("[CLUSTER SETTINGS] "+invalid);}
        if(message.equals("maps.status.live")&&phoneChange())message="maps.status.restartAA";
    }
    private static void save(int[] next)throws IOException{
        Path path=desired(),parent=path.toAbsolutePath().getParent();
        byte[] bytes=serialize(next).getBytes(StandardCharsets.US_ASCII);
        if(bytes.length>MAX_BYTES)throw new IOException("settings file too large");
        // No polling. Check for external edits only at an explicit user save.
        byte[] current=Files.exists(path,LinkOption.NOFOLLOW_LINKS)?read(path):null;
        if(!Arrays.equals(current,loadedFile))throw new IOException("reopen settings; file changed");
        Files.createDirectories(parent);Path temp=Files.createTempFile(parent,".cluster-map-",".ini");
        try{
            try(FileOutputStream out=new FileOutputStream(temp.toFile())){out.write(bytes);out.getFD().sync();}
            // Refuse non-atomic replacement; a failed save retains the last valid file.
            Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);loadedFile=bytes;
        }finally{Files.deleteIfExists(temp);}
    }
    static void validate(int[] v){
        if(v.length!=COUNT)throw new IllegalArgumentException("Invalid settings count");
        for(int i=0;i<COUNT;i++)if(v[i]<MIN[i]||v[i]>MAX[i])throw new IllegalArgumentException("Invalid "+KEYS[i]);
        if(v[4]+v[5]>=480||v[6]+v[7]>=1280)throw new IllegalArgumentException("Margins overlap");
    }
    static String serialize(int[] v){
        validate(v);StringBuilder out=new StringBuilder();String section="";
        for(int i=0;i<COUNT;i++){
            int dot=KEYS[i].indexOf('.');String next=KEYS[i].substring(0,dot);
            if(!next.equals(section)){if(out.length()>0)out.append('\n');out.append('[').append(next).append("]\n");section=next;}
            String value=i==13?LOGS[v[i]]:isBoolean(BASE+i)?String.valueOf(v[i]!=0):String.valueOf(v[i]);
            out.append(KEYS[i].substring(dot+1)).append('=').append(value).append('\n');
        }return out.toString();
    }
    static int[] parse(String text){
        if(text.indexOf(0)>=0||text.getBytes(StandardCharsets.US_ASCII).length>MAX_BYTES)throw new IllegalArgumentException("Invalid config size");
        int[] result=DEFAULTS.clone();result[3]=0; // Missing INI keys use the receiver defaults, not the Reset preset.
        Set<String> seen=new HashSet<String>();String section="";
        for(String raw:text.split("\n",-1)){
            int hash=raw.indexOf('#'),semi=raw.indexOf(';'),end=raw.length();if(hash>=0)end=Math.min(end,hash);if(semi>=0)end=Math.min(end,semi);
            String line=trim(raw.substring(0,end));if(line.isEmpty())continue;
            if(line.equals("[features]")||line.equals("[image]")||line.equals("[guard]")||line.equals("[diagnostics]")){section=line.substring(1,line.length()-1);continue;}
            int eq=line.indexOf('=');if(eq<0)throw new IllegalArgumentException("Invalid config line");
            String key=section+"."+trim(line.substring(0,eq)),value=trim(line.substring(eq+1));int at=Arrays.asList(KEYS).indexOf(key);
            if(at<0||!seen.add(key))throw new IllegalArgumentException("Unknown or duplicate setting");
            if(isBoolean(BASE+at)){if(!value.equals("true")&&!value.equals("false"))throw new IllegalArgumentException("Invalid boolean");result[at]=value.equals("true")?1:0;}
            else if(at==13){int log=Arrays.asList("error","info","debug").indexOf(value);if(log<0)throw new IllegalArgumentException("Invalid log level");result[at]=log;}
            else{if(!value.matches("[+-]?[0-9]+")||(MIN[at]>=0&&value.startsWith("-")))throw new IllegalArgumentException("Invalid number");result[at]=Integer.parseInt(value);}
        }validate(result);return result;
    }
    private static String trim(String value){int a=0,b=value.length();while(a<b&&space(value.charAt(a)))a++;while(b>a&&space(value.charAt(b-1)))b--;return value.substring(a,b);}
    private static boolean space(char c){return c==' '||c=='\t'||c=='\r';}
}
