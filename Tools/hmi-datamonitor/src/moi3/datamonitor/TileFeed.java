package moi3.datamonitor;

import java.util.*;
import java.util.function.Consumer;

/** Optional, read-only module bridge. Always the live book, never the demo selection. */
public final class TileFeed {
    private static volatile SignalBook live;
    private static Consumer<String> readingListener;
    private static volatile java.util.function.LongConsumer torqueReader;
    static volatile String temperaturePreference="";
    static volatile String pressurePreference="",distancePreference="",speedPreference="";
    private static final Set<String> CORE=new HashSet<String>(Arrays.asList("outside.temperature","drive.torque","generator.load","heading","altitude","sport.power","sport.pressure","accel.lateral","accel.longitudinal","frontWheelAngle","steeringWheelAngle","brakePressure","acceleratorPosition","recuperation","rpm","power","pressure","voltage","gearbox","oil","coolant","fl","fr","rl","rr","tfl","tfr","trl","trr"));
    /** Must equal RsiVehicleDecoder.IDS (test_rsi_vehicle checks); not referenced so TileFeed stays dependency-free. */
    static {CORE.addAll(Arrays.asList("fuel","soc","boardnet.voltage","elec","yaw","gear.current","gear.recommended","gear.mode","gear.reverse","pdc","cta","lights","doors","climate",
        "rsi.engine.relativePressure","rsi.engine.maxPressure","rsi.engine.power","rsi.engine.absolutePressure",
        "consumption.current.primary","consumption.short.primary","consumption.short.secondary","consumption.long.primary","consumption.long.secondary"));}
    static {CORE.addAll(Arrays.asList("dsi.vehicleSpeed","dsi.clusterSpeed","dsi.esp.oversteer","dsi.esp.understeer","fuel.remaining","battery.remainingEnergy",SignalBook.NORMALIZED_TORQUE,SignalBook.SAMPLED_TORQUE,"consumption.current"));}
    static {
        CORE.addAll(Arrays.asList(SignalBook.TYRE_TARGET_IDS));
        CORE.addAll(Arrays.asList(SignalBook.TYRE_STATUS_IDS));
    }
    private static final Map<String,Lease> leases=new HashMap<String,Lease>();
    private static Set<String> monitor=Collections.emptySet();private static boolean covered;
    static final long LEASE_MS=3000;
    private static final class Lease {final Set<String> ids;final long at;Lease(Set<String> ids,long at){this.ids=ids;this.at=at;}}
    private TileFeed(){}
    static synchronized void bind(SignalBook source){
        if(live!=source){
            if(live!=null)live.setReadingListener(null);
            live=source;
            if(source!=null)source.setReadingListener(readingListener);
        }
        held.clear();
    }

    /** Observe commits for requested tile readings, including inputs to derived values. Runs on the source thread. */
    public static synchronized void setReadingListener(String[] ids,Consumer<Set<String>> listener){
        readingListener=null;
        if(listener!=null&&ids!=null&&ids.length>0){
            Map<String,Set<String>> affected=new HashMap<String,Set<String>>();
            for(String id:ids)if(CORE.contains(id)){
                for(String source:SportSources.expand(Collections.singleton(id)))
                    affected.computeIfAbsent(source,key->new HashSet<String>()).add(id);
            }
            affected.replaceAll((source,readings)->Collections.unmodifiableSet(readings));
            readingListener=source->{
                Set<String> changed=affected.get(source);
                if(changed!=null)listener.accept(changed);
            };
        }
        if(live!=null)live.setReadingListener(readingListener);
    }
    /** Renewed only for rendered custom pages; expires if their module/view disappears. */
    public static void request(String consumer,String[] ids){request(consumer,ids,System.nanoTime()/1000000);}
    static synchronized void request(String consumer,String[] ids,long now) {
        if(consumer==null||!consumer.matches("[A-Za-z0-9_.-]{1,64}"))throw new IllegalArgumentException("Invalid consumer");
        Set<String> selected=new HashSet<String>();if(ids!=null)for(String id:ids)if(CORE.contains(id))selected.add(id);
        if(selected.isEmpty())leases.remove(consumer);else leases.put(consumer,new Lease(selected,now));
    }
    static synchronized void monitor(boolean visible,Collection<String> ids) {
        covered=visible;Set<String> selected=new HashSet<String>(ids);selected.retainAll(CORE);monitor=selected;
    }
    static Set<String> demand(){return demand(System.nanoTime()/1000000);}
    static synchronized Set<String> demand(long now) {
        Set<String> result=new HashSet<String>(monitor);
        Iterator<Lease> iterator=leases.values().iterator();while(iterator.hasNext()) {
            Lease lease=iterator.next();if(now-lease.at>=LEASE_MS)iterator.remove();else if(!covered)result.addAll(lease.ids);
        }
        return result;
    }
    static SignalBook nativeBook(){return live;}
    static void setTorqueReader(java.util.function.LongConsumer reader){torqueReader=reader;}
    public static Map<String,String> snapshot() {
        return snapshot(System.nanoTime()/1000000);
    }
    static Map<String,String> snapshot(long now) {
        java.util.function.LongConsumer reader=torqueReader;
        if(reader!=null)reader.accept(now);
        return observedSnapshot(now);
    }
    /** Read committed samples in response to a notification without polling the torque source again. */
    public static Map<String,String> observedSnapshot(){return observedSnapshot(System.nanoTime()/1000000);}

    private static Map<String,String> observedSnapshot(long now) {
        Map<String,String> out=new HashMap<String,String>();
        out.put("schema","1");out.put("origin",Boolean.getBoolean("moi3.oncar")?"HMI":"SIMULATOR");
        out.put("temperature.preference",temperaturePreference);
        out.put("pressure.preference",pressurePreference);
        out.put("distance.preference",distancePreference);
        out.put("speed.preference",speedPreference);
        SignalBook book=live;if(book==null)return Collections.unmodifiableMap(out);
        Map<String,SignalBook.Signal> all=new HashMap<String,SignalBook.Signal>();
        for(SignalBook.Signal signal:book.signals()) {
            all.put(signal.id,signal);
            if(!CORE.contains(signal.id))continue;String key=signal.id+".";
            out.put(key+"raw",signal.raw);out.put(key+"unit",signal.unit);
            if(signal.minimum!=null)out.put(key+"minimum",Double.toString(signal.minimum));
            if(signal.maximum!=null)out.put(key+"maximum",Double.toString(signal.maximum));
            if(signal.scaleMinimum!=null&&signal.scaleMaximum!=null){out.put(key+"scale.min",Double.toString(signal.scaleMinimum));out.put(key+"scale.max",Double.toString(signal.scaleMaximum));out.put(key+"scale.unit",signal.scaleUnit);}
            out.put(key+"state",signal.state(now));out.put(key+"flags",signal.flags);
            out.put(key+"valid",Boolean.toString(signal.valid));out.put(key+"supported",Boolean.toString(signal.supported));
            out.put(key+"count",Long.toString(signal.count));out.put(key+"received",Long.toString(signal.received));
        }
        SportSources.apply(out,all,now);
        hold(out,now);
        return Collections.unmodifiableMap(out);
    }
    // ---- last-known hold (process-wide, in-JVM only) ---------------------------------------------------------------
    /**
     * Hold policy table, the ONE place. Value = {staleHoldMs, invalidGraceMs}; -1 = unlimited.
     * stale: no new callback (older than SignalBook.STALE_MS, paused or not yet re-subscribed) while the last value was valid;
     * measured from that value's own callback time. invalid: the car explicitly reports valid=false (or a placeholder is rejected);
     * measured from the first snapshot that saw it, and only a value that was valid once is ever held.
     */
    static final long FOREVER=-1,FAST_MS=FOREVER;
    private static final Map<String,long[]> POLICY=new HashMap<String,long[]>();
    static {
        for(String id:new String[]{"rpm","power","pressure","sport.power","sport.pressure","accel.lateral","accel.longitudinal","frontWheelAngle","heading","elec","yaw","pdc","cta"})
            POLICY.put(id,new long[]{FAST_MS,FAST_MS});
    }
    /** Slow signals (temperatures, tyres, voltage, SoC, altitude, gear, lights, doors, climate): hold unlimited. */
    static long[] policy(String id){long[] p=POLICY.get(id);return p==null?new long[]{FOREVER,FOREVER}:p;}
    private static final class Held {
        final String raw,unit,flags,received,count,minimum,maximum;final long receivedMs;long invalidSince=-1;
        Held(String raw,String unit,String flags,String received,String count,long receivedMs,String minimum,String maximum){this.raw=raw;this.unit=unit;this.flags=flags;this.received=received;this.count=count;this.receivedMs=receivedMs;this.minimum=minimum;this.maximum=maximum;}
    }
    private static final Map<String,Held> held=new HashMap<String,Held>();
    private static boolean within(long limit,long since,long now){return limit<0||now-since<=limit;}
    /** Rewrites STALE / paused / explicitly invalid entries to the last valid value with state "LAST KNOWN". Never invents a value. */
    private static synchronized void hold(Map<String,String> out,long now) {
        for(String id:CORE) {
            String key=id+".",state=out.get(key+"state");if(state==null)continue;
            if(id.equals("recuperation")||id.equals("drive.torque")||id.equals(SignalBook.NORMALIZED_TORQUE)||id.equals(SignalBook.SAMPLED_TORQUE)||id.equals("generator.load")||
               id.equals("fuel.remaining")||id.equals("battery.remainingEnergy")||id.equals("boardnet.voltage")||id.equals("gear.recommended")||
               id.equals("dsi.vehicleSpeed")||id.equals("dsi.clusterSpeed")||id.startsWith("dsi.esp.")||id.startsWith("rsi.engine.")||id.startsWith("consumption.")||
               id.startsWith(SignalBook.TYRE_TARGET_PREFIX)||id.startsWith(SignalBook.TYRE_STATUS_PREFIX)){held.remove(id);continue;}
            String raw=out.get(key+"raw"),valid=out.get(key+"valid"),supported=out.get(key+"supported");
            long count;try{count=Long.parseLong(out.get(key+"count"));}catch(RuntimeException none){count=0;}
            boolean readable=raw!=null&&!raw.isEmpty()&&!"--".equals(raw)&&!"null".equals(raw);
            Held h=held.get(id);
            if("VALID".equals(state)&&"true".equals(valid)&&"true".equals(supported)&&count>=1&&readable) {
                held.put(id,new Held(raw,out.get(key+"unit"),out.get(key+"flags"),out.get(key+"received"),Long.toString(count),parse(out.get(key+"received")),out.get(key+"minimum"),out.get(key+"maximum")));continue;
            }
            if(h==null||"UNSUPPORTED".equals(state)||"false".equals(supported))continue;
            // SportSources rejected the live reading (implausible / placeholder such as RSI boost 0 or zero power under load): "--", never a last value.
            String flags=out.get(key+"flags");if(!"true".equals(valid)&&flags!=null&&flags.startsWith("RSI ")){held.remove(id);continue;}
            long[] p=policy(id);long received=parse(out.get(key+"received"));
            boolean explicitInvalid=received>=0&&!"true".equals(valid);
            boolean keep;
            if(explicitInvalid){if(h.invalidSince<0)h.invalidSince=now;keep=within(p[1],h.invalidSince,now);}
            else{h.invalidSince=-1;keep=within(p[0],h.receivedMs,now);}
            if(!keep)continue;
            out.put(key+"raw",h.raw);out.put(key+"unit",h.unit==null?"?":h.unit);out.put(key+"state","LAST KNOWN");
            out.put(key+"valid","true");out.put(key+"supported","true");out.put(key+"count",h.count);out.put(key+"received",h.received==null?"-1":h.received);
            out.put(key+"flags","last known; "+(h.flags==null?"":h.flags));
            out.remove(key+"minimum");out.remove(key+"maximum");
            if(h.minimum!=null)out.put(key+"minimum",h.minimum);
            if(h.maximum!=null)out.put(key+"maximum",h.maximum);
        }
    }
    private static long parse(String v){try{return Long.parseLong(v);}catch(RuntimeException none){return -1;}}
}
