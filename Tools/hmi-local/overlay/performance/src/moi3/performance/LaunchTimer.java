package moi3.performance;

/**
 * Session timer of one launch page: STOPPED -> ARMED -> RUNNING -> DONE, from the selected speed source.
 * A standing start (from 0) arms after a brief standstill and starts on movement; a rolling start (from above 0)
 * arms below its start speed and starts when the speed crosses it upwards. Both end at the target speed.
 * Pure arithmetic without widgets or allocation. Results live in memory only and are lost with the HMI process.
 * update() runs with every refresh of a visible page; a longer pause means the page was hidden and aborts a run.
 */
final class LaunchTimer {
    static final int STOPPED = 0, ARMED = 1, RUNNING = 2, DONE = 3;
    /** What the page tells the driver. BELOW: a rolling start needs the speed below its start speed first. */
    enum Status { NO_DATA, REVERSE, STOP, BELOW, READY, RUNNING, DONE }
    /** Page kinds of the launch family. Kind 50 is intentionally unused. */
    static final int PAGE_0_100 = 49, PAGE_0_60 = 51, PAGE_80_120 = 52;
    /** Keep session bests comparable by recording each speed source independently. */
    private static final LaunchTimer[][] SESSION = {
        {new LaunchTimer(0, 100), new LaunchTimer(0, 60), new LaunchTimer(80, 120)},
        {new LaunchTimer(0, 100), new LaunchTimer(0, 60), new LaunchTimer(80, 120)}
    };
    /** Moving from this speed on, at rest up to this speed. */
    static final double MOVE_KMH = 1, REST_KMH = 0.5;
    /** Fastest believable average acceleration over a segment (about 1.4 g); anything quicker is a glitched sample. */
    static final double MAX_KMH_PER_S = 50;
    /** At rest this long before the timer arms; a run back at rest this long is abandoned; rest needed after a result. */
    static final long ARM_MS = 300, ABORT_MS = 300, REARM_MS = 1000;
    /** No refresh for this long means the page was hidden; the slow gap applies without the fast refresh. */
    static final long GAP_MS = 700, SLOW_GAP_MS = 2500;
    /** A longer run is no launch; a speed sample older than this makes a run unreliable. */
    static final long MAX_RUN_MS = 30000, MAX_SAMPLE_AGE_MS = 1500;
    /** Samples further apart are not interpolated. */
    private static final long MAX_INTERPOLATION_MS = 250;

    /** Start and end speed of the segment in km/h; a start above 0 is a rolling start. */
    final double from, target;
    private final boolean rolling;

    int state = STOPPED;
    /** Latest accepted speed in km/h, NaN without a usable signal. */
    double speed = Double.NaN;
    /** Time of the current run, or of the finished one, in seconds; NaN when there is none. */
    double elapsed = Double.NaN;
    /** Results of this session in seconds, NaN before the first finished run. */
    double last = Double.NaN, best = Double.NaN;
    /** The finished run is the best of the session. */
    boolean newBest;
    boolean reverse;
    /** Finished runs of this session. */
    int runs;
    private long lastTick = -1;
    private double startAt, prevAt = Double.NaN, prevSpeed = Double.NaN;
    private long lastSampleAt = Long.MIN_VALUE;
    private long restSince = -1, belowSince = -1, stopSince = -1;

    /** The 0-100 km/h timer. */
    LaunchTimer() {
        this(0, 100);
    }

    LaunchTimer(double from, double target) {
        this.from = from;
        this.target = target;
        this.rolling = from > 0;
    }

    static boolean page(int kind) {
        return kind == PAGE_0_100 || kind == PAGE_0_60 || kind == PAGE_80_120;
    }

    /** The session timer of a launch page for the chosen speed source. */
    static LaunchTimer forPage(int kind,int speedKind) {
        LaunchTimer[] timers=SESSION[speedKind==VehicleReadings.CLUSTER_SPEED?1:0];
        switch (kind) {
            case PAGE_0_100: return timers[0];
            case PAGE_0_60: return timers[1];
            case PAGE_80_120: return timers[2];
            default: throw new IllegalArgumentException("Not a launch page: " + kind);
        }
    }

    static void cancelInProgress() {
        for(LaunchTimer[] source:SESSION)for(LaunchTimer timer:source)timer.gap();
    }

    boolean rolling() {
        return rolling;
    }

    void update(long now, boolean valid, double kmh, long sampleAt, boolean reverseGear, long gapMs) {
        if (lastTick >= 0 && now - lastTick > gapMs) gap();
        lastTick = now;
        reverse = reverseGear;
        if (valid && !(kmh >= 0 && kmh < Double.POSITIVE_INFINITY)) valid = false;
        if (valid && state == RUNNING && now - sampleAt > MAX_SAMPLE_AGE_MS) valid = false;
        if (!valid) {
            noData();
            return;
        }
        speed = kmh;
        boolean fresh = sampleAt != lastSampleAt;
        lastSampleAt = sampleAt;
        if (reverseGear) {
            if (state != DONE) {
                state = STOPPED;
                elapsed = Double.NaN;
            }
            restSince = belowSince = -1;
            remember(sampleAt, kmh, fresh);
            return;
        }
        switch (state) {
            case STOPPED:
                if (rolling) {
                    if (kmh < from) {
                        state = ARMED;
                        belowSince = -1;
                    }
                } else if (kmh <= REST_KMH) {
                    if (restSince < 0) restSince = now;
                    if (now - restSince >= ARM_MS) {
                        state = ARMED;
                        belowSince = -1;
                    }
                } else restSince = -1;
                break;
            case ARMED:
                if (kmh >= (rolling ? from : MOVE_KMH)) {
                    state = RUNNING;
                    belowSince = -1;
                    startAt = startedAt(sampleAt, kmh);
                    elapsed = Math.max(0, (sampleAt - startAt) / 1000.0);
                    newBest = false;
                }
                break;
            case RUNNING:
                if (kmh >= target) finish(sampleAt, kmh);
                else if (now - startAt > MAX_RUN_MS) {
                    state = STOPPED;
                    restSince = -1;
                    elapsed = Double.NaN;
                } else if (rolling && kmh < from) {
                    // Back below the start speed: no rolling run any more, ready for the next one.
                    state = ARMED;
                    elapsed = Double.NaN;
                    belowSince = -1;
                } else if (!rolling && kmh <= REST_KMH) {
                    if (belowSince < 0) belowSince = now;
                    if (now - belowSince >= ABORT_MS) {
                        state = ARMED;
                        elapsed = Double.NaN;
                        belowSince = -1;
                    } else elapsed = Math.max(0, (now - startAt) / 1000.0);
                } else {
                    belowSince = -1;
                    elapsed = Math.max(0, (now - startAt) / 1000.0);
                }
                break;
            default:
                if (below(kmh)) {
                    if (stopSince < 0) stopSince = now;
                    if (now - stopSince > REARM_MS) {
                        state = ARMED;
                        elapsed = Double.NaN;
                        newBest = false;
                        stopSince = -1;
                    }
                } else stopSince = -1;
        }
        remember(sampleAt, kmh, fresh);
    }

    /** At rest for a standing start, below the start speed for a rolling one. */
    private boolean below(double kmh) {
        return rolling ? kmh < from : kmh <= REST_KMH;
    }

    private void finish(long sampleAt, double kmh) {
        double runMs = reachedAt(sampleAt, kmh) - startAt;
        elapsed = runMs / 1000.0;
        stopSince = -1;
        // Check the estimated crossing so a late callback can still report a finish at the deadline.
        if (!(elapsed >= (target - from) / MAX_KMH_PER_S && runMs <= MAX_RUN_MS)) {
            elapsed = Double.NaN;
            state = STOPPED;
            restSince = belowSince = -1; // a standing start must rest again before it re-arms
            return;
        }
        last = elapsed;
        newBest = !(elapsed >= best);
        if (newBest) best = elapsed;
        runs++;
        state = DONE;
    }

    Status status() {
        if (state == DONE) return Status.DONE;
        if (state == RUNNING) return Status.RUNNING;
        if (state == ARMED) return Status.READY;
        if (reverse) return Status.REVERSE;
        if (!Double.isFinite(speed)) return Status.NO_DATA;
        if (rolling) return speed < from ? Status.READY : Status.BELOW;
        return speed <= REST_KMH ? Status.READY : Status.STOP;
    }

    /** The finished run is the best of the session. */
    boolean record() {
        return state == DONE && newBest;
    }

    /** Translation key of the status line; null when there is nothing to say. */
    String noteKey() {
        switch (status()) {
            case NO_DATA: return "tile.launch.noData";
            case REVERSE: return "tile.launch.reverse";
            case STOP: return "tile.launch.stop";
            case BELOW: return "tile.launch.below";
            case READY: return "tile.launch.ready";
            case DONE: return record() ? "tile.launch.newBest" : "tile.launch.done";
            default: return null;
        }
    }

    /** The one argument of the "below" line: the start speed. */
    String noteArgument() {
        return Integer.toString((int) Math.round(from));
    }

    /** Best time of the session in tenths of a second, -1 before the first finished run. */
    int bestTenths() {
        return Double.isFinite(best) ? (int) Math.round(best * 10) : -1;
    }

    /** Time to show in tenths of a second: running time truncated, result rounded, 0 when ready, -1 for none. */
    int tenths() {
        switch (status()) {
            case RUNNING: return (int) Math.floor(elapsed * 10 + 1e-9);
            case DONE: return (int) Math.round(elapsed * 10);
            case READY: return 0;
            default: return -1;
        }
    }

    /** Progress of the run from the start to the end speed, 0..1: empty without a run, full after a finished one. */
    double progress() {
        switch (status()) {
            case DONE: return 1;
            case RUNNING: return Math.max(0, Math.min(1, (speed - from) / (target - from)));
            default: return 0;
        }
    }

    /** Progress in 0..1000. */
    int fraction() {
        return (int) Math.round(progress() * 1000);
    }

    static String format(int tenths) {
        return (tenths / 10) + "." + (tenths % 10);
    }

    private void remember(long sampleAt, double kmh, boolean fresh) {
        if (!fresh) return;
        prevAt = sampleAt;
        prevSpeed = kmh;
    }

    /** No usable speed drops a run in progress; a finished time stays. */
    private void noData() {
        speed = Double.NaN;
        prevAt = prevSpeed = Double.NaN;
        restSince = belowSince = stopSince = -1;
        if (state != DONE) {
            state = STOPPED;
            elapsed = Double.NaN;
        }
    }

    /** A run cannot be timed across a page that was not refreshed. */
    private void gap() {
        prevAt = prevSpeed = Double.NaN;
        restSince = belowSince = stopSince = -1;
        if (state != DONE) {
            state = STOPPED;
            elapsed = Double.NaN;
        }
    }

    private boolean pair(long sampleAt, double kmh) {
        return !Double.isNaN(prevAt) && sampleAt - prevAt > 0 && sampleAt - prevAt <= MAX_INTERPOLATION_MS && kmh > prevSpeed;
    }

    /**
     * Start of the run. Standing: the speed line through the previous and this sample extended back to 0 km/h, not before
     * the previous sample. Rolling: where that line crosses the start speed between the two samples.
     */
    private double startedAt(long sampleAt, double kmh) {
        if (!pair(sampleAt, kmh)) return sampleAt;
        double slope = (kmh - prevSpeed) / (sampleAt - prevAt);
        if (rolling) return prevSpeed < from ? prevAt + (from - prevSpeed) / slope : sampleAt;
        return Math.max(prevAt, Math.min(sampleAt, sampleAt - kmh / slope));
    }

    /** Where the speed line through the previous and this sample reaches the target. */
    private double reachedAt(long sampleAt, double kmh) {
        if (!pair(sampleAt, kmh) || prevSpeed >= target) return sampleAt;
        return prevAt + (target - prevSpeed) / (kmh - prevSpeed) * (sampleAt - prevAt);
    }
}
