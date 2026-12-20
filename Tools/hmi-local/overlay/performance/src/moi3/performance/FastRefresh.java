package moi3.performance;

import com.lge.mib3oi.dsi.base.ServiceManager;
import de.vw.mib.event.dispatcher.FrameworkEventDispatcher;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.atomic.AtomicBoolean;
import org.osgi.framework.ServiceReference;

/**
 * Fast refresh for pages with dynamic readings.
 * The 1 s module tick stays the slow path and the only one that registers/visits; this timer exists
 * only while at least one fast page is on screen and posts a coalesced task to the HMI event thread
 * (same hand-off as the loader pump). One failure disables the fast path and the slow path carries on.
 */
final class FastRefresh {
    static final long PERIOD_MS=100;
    private static final AtomicBoolean queued=new AtomicBoolean();
    private static Timer timer;
    private static volatile boolean disabled;
    static volatile int posted;
    private FastRefresh(){}

    /** Called on the event thread once per slow tick with whether a fast dial is visible. */
    static synchronized void want(boolean wanted) {
        if(disabled)wanted=false;
        if(wanted&&timer==null) {
            timer=new Timer("moi3-dial-fast",true);
            timer.schedule(new TimerTask(){public void run(){post();}},PERIOD_MS,PERIOD_MS);
        } else if(!wanted&&timer!=null) {
            timer.cancel();timer=null;
        }
    }
    static synchronized boolean running(){return timer!=null;}
    static boolean disabled(){return disabled;}

    static FrameworkEventDispatcher dispatcher(){
        if(ServiceManager.bundleContext==null)return null;
        ServiceReference reference=ServiceManager.bundleContext.getServiceReference(FrameworkEventDispatcher.class.getName());
        return reference==null?null:(FrameworkEventDispatcher)ServiceManager.bundleContext.getService(reference);
    }

    private static void post() {
        if(disabled||queued.get())return;
        try {
            FrameworkEventDispatcher dispatcher=dispatcher();
            if(dispatcher==null||!queued.compareAndSet(false,true))return;
            posted++;
            dispatcher.invoke(new Runnable(){public void run(){
                try{PerformancePage.fastTick();}
                catch(Throwable error){fail(error);}
                finally{queued.set(false);}
            }});
        } catch(Throwable error) {queued.set(false);fail(error);}
    }
    private static void fail(Throwable error) {
        disabled=true;
        System.err.println("[PERFORMANCE] fast dial refresh disabled (1 Hz tick continues): "+error);
        want(false);
    }
}
