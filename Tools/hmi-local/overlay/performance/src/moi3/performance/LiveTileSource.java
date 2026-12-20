package moi3.performance;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Optional module integration: no dependency, new subscriptions, files or control calls. */
final class LiveTileSource {
    static final boolean PRESENT=LiveTileSource.class.getResource("/moi3/datamonitor/TileFeed.class")!=null;
    private static Method snapshot;
    static volatile Map<?,?> dialFeed=java.util.Collections.emptyMap();
    private static Method request;
    private static Method setReadingListener, observedSnapshot;
    private static boolean checkedReadingEvents;
    private static Set<String> observed=Collections.emptySet();
    private static long retry;
    private static final LastTileReadings history=new LastTileReadings();
    private LiveTileSource(){}
    static void visible(java.util.Set<String> ids) {
        if(!PRESENT)return;
        try {
            if(request==null)request=Class.forName("moi3.datamonitor.TileFeed").getMethod("request",String.class,String[].class);
            request.invoke(null,"tiles",ids.toArray(new String[ids.size()]));
        }catch(Exception ignored){}catch(LinkageError ignored){}
    }

    /** Register only the displayed readings. Older DataMonitor modules keep the periodic refresh path. */
    static boolean observe(Set<String> ids,Consumer<Set<String>> listener){
        if(!PRESENT)return false;
        try{
            if(!checkedReadingEvents){
                checkedReadingEvents=true;
                Class<?> feed=Class.forName("moi3.datamonitor.TileFeed");
                observedSnapshot=feed.getMethod("observedSnapshot");
                setReadingListener=feed.getMethod("setReadingListener",String[].class,Consumer.class);
            }
            if(setReadingListener==null)return false;
            if(!observed.equals(ids)){
                setReadingListener.invoke(null,ids.toArray(new String[ids.size()]),ids.isEmpty()?null:listener);
                observed=new HashSet<String>(ids);
            }
            return true;
        }catch(Exception|LinkageError unavailable){return false;}
    }

    static PerformanceValues readObserved(){
        refreshFeed(observedSnapshot);
        return PerformanceValues.fromFeed(dialFeed,Boolean.getBoolean("moi3.oncar"));
    }

    /** Refresh cached readings on the fast path. The slow path binds TileFeed. */
    static void refreshDial(){refreshFeed(snapshot);}

    private static void refreshFeed(Method method) {
        if(method==null)return;
        try {
            Object value=method.invoke(null);
            if(value instanceof Map)dialFeed=history.present((Map<?,?>)value);
        }catch(Exception ignored){}catch(LinkageError ignored){}
    }
    static PerformanceValues read(boolean onCar) {
        if(!PRESENT)return PerformanceValues.unavailable("Data unavailable");
        try {
            if(snapshot==null) {
                long now=System.nanoTime()/1000000;
                if(now<retry)return PerformanceValues.unavailable("Data unavailable");
                retry=now+5000;
                snapshot=Class.forName("moi3.datamonitor.TileFeed").getMethod("snapshot");
            }
            Object value=snapshot.invoke(null);
            if(value instanceof Map)dialFeed=history.present((Map<?,?>)value);
        }catch(Exception | LinkageError ignored){}
        return PerformanceValues.fromFeed(dialFeed,onCar);
    }
}
