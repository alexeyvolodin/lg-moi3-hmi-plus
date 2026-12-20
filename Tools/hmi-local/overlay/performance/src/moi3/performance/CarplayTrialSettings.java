package moi3.performance;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;
import java.util.UUID;

/** Experimental cluster receiver requests are handled by the installed root worker. */
final class CarplayTrialSettings {
    static final int KIND=120;
    private static volatile String state="unavailable";
    private static volatile String request;
    private static volatile long revision;
    private static boolean started;
    private static long sentAt;
    private CarplayTrialSettings(){}

    static String label(){return TileText.text("maps.carplay.label");}
    static long revision(){start();return revision;}
    static boolean active(){return "starting".equals(state)||"ready".equals(state)||"live".equals(state);}
    static boolean enabled(){start();return request==null&&(active()||"idle".equals(state)||"error".equals(state));}
    static String option(int index){
        start();
        if(index==0)return TileText.text("maps.carplay.state."+state);
        if(index==1)return TileText.text(active()?"maps.carplay.stop":"maps.carplay.start");
        throw new IllegalArgumentException("CarPlay option");
    }
    static synchronized void select(int index){
        if(index!=1||!enabled())return;
        request=active()?"carplay-stop":"carplay-start";
        sentAt=0;revision++;
    }
    private static synchronized void update(String next){
        if(!next.equals(state)){state=next;revision++;}
    }
    private static void poll()throws IOException{
        Path root=ToolboxSettings.directory(),status=root.resolve("carplay.properties");
        if(!Files.isRegularFile(status,LinkOption.NOFOLLOW_LINKS)||Files.size(status)>2048){
            if(request!=null){request=null;revision++;}update("unavailable");return;
        }
        Properties record=new Properties();
        try(InputStream in=Files.newInputStream(status)){record.load(in);}
        String next=record.getProperty("state","unavailable");
        if(!next.matches("idle|checking|starting|ready|live|restoring|error|rebootRequired|unavailable"))next="unavailable";
        synchronized(CarplayTrialSettings.class){
            String previous=state;
            if(request!=null&&sentAt!=0){
                if(!next.equals(previous)||System.nanoTime()-sentAt>60000000000L){request=null;sentAt=0;revision++;}
            }
            update(next);
            if(request==null||sentAt!=0)return;
            Path requests=root.resolve("requests");
            if(!Files.isDirectory(requests,LinkOption.NOFOLLOW_LINKS)){request=null;update("unavailable");revision++;return;}
            String id=UUID.randomUUID().toString();Path tmp=requests.resolve(id+".tmp");
            try{
                byte[] data=(request+"\n"+id+"\n").getBytes(StandardCharsets.US_ASCII);
                try(FileOutputStream out=new FileOutputStream(tmp.toFile())){out.write(data);out.getFD().sync();}
                Files.move(tmp,requests.resolve(id+".request"),StandardCopyOption.ATOMIC_MOVE);
                sentAt=System.nanoTime();
            }finally{Files.deleteIfExists(tmp);}
        }
    }
    private static synchronized void start(){
        if(started)return;started=true;
        Thread worker=new Thread(()->{
            while(true){
                try{poll();}
                catch(IOException|RuntimeException failure){
                    synchronized(CarplayTrialSettings.class){request=null;sentAt=0;update("unavailable");revision++;}
                }
                try{Thread.sleep(500);}catch(InterruptedException stopped){return;}
            }
        },"HMI+ CarPlay trial settings");worker.setDaemon(true);worker.start();
    }
}
