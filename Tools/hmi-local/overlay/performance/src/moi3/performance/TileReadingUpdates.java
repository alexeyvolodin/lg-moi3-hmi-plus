package moi3.performance;

import de.vw.mib.event.dispatcher.FrameworkEventDispatcher;
import java.util.HashSet;
import java.util.Set;

/** Coalesce provider callbacks before touching the HMI event thread. */
final class TileReadingUpdates {
    private static Set<String> pending=new HashSet<String>();
    private static boolean queued;
    private static volatile boolean disabled;

    private TileReadingUpdates(){}

    static boolean enabled(){return !disabled;}

    static void receive(Set<String> readings){
        synchronized(TileReadingUpdates.class){
            if(disabled)return;
            pending.addAll(readings);
            if(queued)return;
            queued=true;
        }
        try{
            FrameworkEventDispatcher dispatcher=FastRefresh.dispatcher();
            if(dispatcher==null)takePending();
            else dispatcher.invoke(TileReadingUpdates::deliver);
        }catch(RuntimeException|LinkageError failure){disable(failure);}
    }

    private static synchronized Set<String> takePending(){
        Set<String> changed=pending;
        pending=new HashSet<String>();
        queued=false;
        return changed;
    }

    private static void deliver(){
        Set<String> changed=takePending();
        try{PerformancePage.readingsChanged(changed);}
        catch(RuntimeException|LinkageError failure){disable(failure);}
    }

    private static void disable(Throwable failure){
        disabled=true;
        takePending();
        System.err.println("[PERFORMANCE] Reading notifications disabled: "+failure);
    }
}
