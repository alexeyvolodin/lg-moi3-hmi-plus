package moi3.performance;

import java.util.Map;

/**
 * Fills a ThemeData from the same sources the standard pages read (the tile feed, PerformanceValues, the audio and
 * monitor samplers), so a themed page always shows what its standard page would show, in the same units. Nothing
 * here touches a widget.
 */
final class ThemeReadings {
    /** Temperature axes and ideal bands in degrees C: engine oil, coolant, gearbox oil. */
    static final double[][] TEMP_AXIS = {{20, 140}, {20, 130}, {20, 130}};
    static final double[][] TEMP_IDEAL = {{90, 110}, {85, 105}, {75, 100}};
    /** One short word per signal (the three mini rings side by side are narrow), so the captions keep a readable size. */
    private static final String[] TEMP_NAMES = {"theme.oilShort", "theme.coolantShort", "instrument.gearboxShort"};
    private static final String[] TEMP_SIGNALS = {"oil", "coolant", "gearbox"};
    /** Top of the rev axis in thousand rpm, formatted once. */
    private static final String RPM_TOP = Integer.toString(VehicleReadings.RPM_MAX / 1000);
    /** Catalogue keys of the tyre captions and of the monitor gauges, spelled out once instead of joined on every refresh. */
    private static final String[] TYRE_KEYS = {"tile.position.frontLeft", "tile.position.frontRight", "tile.position.rearLeft", "tile.position.rearRight"};
    private static final String[] MONITOR_KEYS = {"tile.monitor.cpu", "tile.monitor.memory", "tile.monitor.storage", "tile.monitor.heap"};
    private static final String[] ENGINE_WORDS = {"tile.temperature.engineCold", "tile.temperature.engineWarming", "tile.temperature.engineReady"};
    private static final String[] COMPASS_WORDS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    /** Signals of the three temperature pages by kind (3 gearbox, 4 coolant, 5 oil) and the order of the summary rows. */
    private static final String[] PAGE_SIGNALS = {"gearbox", "coolant", "oil"};
    private static final int[] PAGE_INDEX = {2, 1, 0};
    private static final String[] SUMMARY_SIGNALS = {"gearbox", "oil", "coolant"};
    private static final int[] SUMMARY_INDEX = {2, 0, 1};

    private ThemeReadings() {
    }

    /** Per-panel state the readings need between calls (peak hold, clock poll). */
    static final class State {
        double peakLeft, peakRight;
        long peakLeftAt, peakRightAt;
        long clockPoll = -1;
        int clockSecond = -1;
        /** The second the clock strings below were formatted for (formatted once per second, not per refresh). */
        int cachedSecond = Integer.MIN_VALUE;
        String cachedText = "--:--", cachedSeconds = "";
    }

    static boolean parse(String text, double[] out) {
        double value = number(text);
        if (!Double.isFinite(value)) return false;
        out[0] = value;
        return true;
    }

    /** The number in the text, or NaN. Texts that cannot be numbers ("--", empty) are rejected without an exception. */
    static double number(String text) {
        if (text == null || !startsLikeNumber(text)) return Double.NaN;
        try {
            double value = Double.parseDouble(text.indexOf(',') < 0 ? text.trim() : text.trim().replace(',', '.'));
            return Double.isFinite(value) ? value : Double.NaN;
        } catch (RuntimeException notANumber) {
            return Double.NaN;
        }
    }

    private static boolean startsLikeNumber(String text) {
        int i = 0, n = text.length();
        while (i < n && text.charAt(i) <= ' ') i++;
        if (i < n && (text.charAt(i) == '-' || text.charAt(i) == '+')) i++;
        if (i < n && text.charAt(i) == '.' || i < n && text.charAt(i) == ',') i++;
        return i < n && text.charAt(i) >= '0' && text.charAt(i) <= '9';
    }

    /** Decimals of the reading as shown, with either separator ("1.42" and "1,42" both give 2). */
    private static int decimals(String text) {
        int dot = Math.max(text.indexOf('.'), text.indexOf(','));
        return dot < 0 ? 0 : text.length() - dot - 1;
    }

    /** Decimal separator of the reading as shown, so axis labels and the max match it ("1,42" gives ","). */
    static String separator(String text) {
        return text != null && text.indexOf(',') >= 0 ? "," : ".";
    }

    /** Fills data for the kind. now is System.nanoTime() / 1e6. Returns false when the kind has no themed layout. */
    static boolean fill(int kind, PerformancePage.PerformanceItem item, ThemeData data, ThemeData.Words words, ThemePalette palette, State state, long now) {
        Map<?, ?> feed = LiveTileSource.dialFeed;
        data.showScale = TileThemeSettings.showValues();
        data.showMax = TileThemeSettings.showMinMax();
        switch (ThemeLayouts.layoutOf(kind)) {
            case ThemeData.SCALAR: scalar(kind, feed, data); return true;
            case ThemeData.TEMPERATURE: temperature(kind, data, words, palette); return true;
            case ThemeData.ROWS3: temperatures(data, words, palette); return true;
            case ThemeData.ROWS2: levels(feed, data, words); return true;
            case ThemeData.TYRES: tyres(data, words); return true;
            case ThemeData.GMETER: gmeter(feed, data, state, now); return true;
            case ThemeData.COMPASS: compass(feed, data); return true;
            case ThemeData.ALTITUDE: altitude(feed, data); return true;
            case ThemeData.SHIFT: shift(feed, item, data, words); return true;
            case ThemeData.CLOCK: clock(data, state, now); return true;
            case ThemeData.VU: vu(data, words); return true;
            case ThemeData.SPECTRUM: spectrum(data, words); return true;
            case ThemeData.MONITOR: monitor(data, words); return true;
            case ThemeData.LAUNCH: launch(item.advanceLaunch(), data, words, palette); return true;
            default: return false;
        }
    }

    /**
     * Ring on a dial face: the ring and the scale numbers of the face share the axis of the standard dial. The temperature
     * pages use the range of the standard dial (PerformancePage.values.temperatureRange, normally -20..180) and not the tighter
     * axis of the plain Ring; the band of the ideal range and the states stay as they are.
     */
    static void faceAxis(int kind, ThemeData data) {
        if (data.layout != ThemeData.TEMPERATURE || kind < 3 || kind > 5) return;
        ThemeData.Cell cell = data.cell(0);
        double[] range = PerformancePage.values.temperatureRange(PAGE_SIGNALS[kind - 3]);
        cell.min = range[0];
        cell.max = range[1];
    }

    // ---- dials ---------------------------------------------------------------------------------------------------

    private static void scalar(int kind, Map<?, ?> feed, ThemeData data) {
        data.begin(ThemeData.SCALAR, 1);
        ThemeData.Cell cell = data.cell(0);
        if (kind == 7 || kind == 9 || kind == 11) {
            boolean horsepower=kind==9&&TileThemeSettings.powerInHorsepower();
            DialTileReadings reading = DialTileReadings.read(feed, kind, true, horsepower);
            boolean usable = reading.valid && (kind != 11 || Math.abs(reading.value) <= 800);
            cell.value = usable ? reading.value : Double.NaN;
            cell.text = usable ? reading.text : "--";
            cell.unit = reading.unit.equals("degree") ? "\u00b0" : reading.unit;
            cell.min = kind == 11 ? -800 : 0;
            cell.max = kind == 7 ? DisplayUnits.pressure(3, "bar", reading.unit) : kind == 9 ? DialTileReadings.powerAxisMax(horsepower) : 800;
            cell.signed = kind == 11;
            cell.reversed = kind == 11;
            // The standard pressure scale is labelled 0..3 in whatever unit is shown.
        } else {
            VehicleReadings.Dial dial = VehicleReadings.dial(feed, kind, TileThemeSettings.powerInHorsepower());
            cell.value = dial.valid ? dial.value : Double.NaN;
            cell.text = dial.valid ? dial.text : "--";
            String unit = dial.valid ? dial.unit : "";
            if ("Normalized".equals(unit)) unit = TileText.text("tile.vehicle.normalized");
            else if ("Norm. sample".equals(unit)) unit = TileText.text("tile.vehicle.normalizedSample");
            cell.unit = unit;
            cell.min = dial.axisMin;
            cell.max = dial.axisMax;
            cell.signed = dial.axisMin < 0;
            cell.consumptionBands = "L/100 km".equals(dial.unit)
                && (kind == VehicleReadings.INSTANT_CONSUMPTION
                    || kind >= VehicleReadings.SHORT_CONSUMPTION_PRIMARY && kind <= VehicleReadings.LONG_CONSUMPTION_SECONDARY);
            if (cell.consumptionBands) cell.max = 50;
        }
        if (cell.signed) {
            // Signed axes carry their sign at both ends; the zero in the middle is labelled by the layouts.
            cell.minText = ThemeKit.scaleLabel(cell.min, separator(cell.text));
            cell.maxText = ThemeKit.signedScaleLabel(cell.max);
        } else if (kind == VehicleReadings.ENGINE_SPEED) {
            cell.minText = "0";
            cell.maxText = ThemeKit.scaleLabel(cell.max / 1000, separator(cell.text));
        } else {
            cell.minText = ThemeKit.scaleLabel(cell.min, separator(cell.text));
            cell.maxText = cell.consumptionBands ? "50+" : ThemeKit.scaleLabel(cell.max, separator(cell.text));
        }
        if (kind == VehicleReadings.ENGINE_SPEED) cell.unit = "rpm";
        // Session maximum, on the same axis as the value; only for plain scalar gauges.
        String gauge = ThemeRegistry.gauge(kind);
        if (!cell.signed && gauge != null && cell.present() && "scalar".equals(VectorDial.classOf(gauge))) {
            double[] extrema = VehicleReadings.drivingDial(kind) ? VehicleReadings.drivingExtrema(feed, kind) : GaugeExtrema.fractions(feed, gauge);
            if (extrema != null && extrema.length > 1 && Double.isFinite(extrema[1]) && extrema[1] > 0) {
                cell.mark = cell.min + extrema[1] * (cell.max - cell.min);
                cell.note = ThemeData.fixed(cell.mark, decimals(cell.text), separator(cell.text));
            }
        }
    }

    private static int tempState(double value, double low, double high, double margin) {
        if (!Double.isFinite(value)) return -1;
        if (value < low) return 0;
        if (value <= high) return 1;
        return value <= high + margin ? 2 : 3;
    }

    private static int stateColor(int state, ThemePalette palette) {
        return state == 0 ? ThemePalette.COOL : state == 1 ? ThemePalette.OK : state == 2 ? ThemePalette.WARN : state == 3 ? ThemePalette.HOT : ThemePalette.CAPTION;
    }

    private static String stateKey(int state) {
        return state == 0 ? "instrument.cold" : state == 1 ? "instrument.ideal" : state == 2 ? "instrument.hot" : state == 3 ? "instrument.excessive" : "instrument.waiting";
    }

    private static double toUnit(double celsius, boolean fahrenheit) {
        return fahrenheit ? celsius * 1.8 + 32 : celsius;
    }

    /** One temperature cell: axis and ideal band of the signal (index into TEMP_*), reading as the standard page formats it. */
    static void temperatureCell(ThemeData.Cell cell, int index, boolean fahrenheit, String reading, String unit, ThemeData.Words words, ThemePalette palette, boolean band) {
        cell.value = number(reading);
        cell.text = reading;
        cell.unit = unit;
        cell.min = toUnit(TEMP_AXIS[index][0], fahrenheit);
        cell.max = toUnit(TEMP_AXIS[index][1], fahrenheit);
        double low = toUnit(TEMP_IDEAL[index][0], fahrenheit), high = toUnit(TEMP_IDEAL[index][1], fahrenheit);
        if (band) {
            cell.idealLow = low;
            cell.idealHigh = high;
        }
        int state = tempState(cell.value, low, high, fahrenheit ? 18 : 10);
        cell.color = state < 0 ? 0 : stateColor(state, palette);
        cell.tag = state < 0 ? "" : ThemeKit.up(words, stateKey(state));
        cell.tagColor = state < 0 ? ThemePalette.CAPTION : stateColor(state, palette);
        cell.minText = ThemeKit.scaleLabel(cell.min, ".");
        cell.maxText = ThemeKit.scaleLabel(cell.max, ".");
    }

    private static void temperature(int kind, ThemeData data, ThemeData.Words words, ThemePalette palette) {
        data.begin(ThemeData.TEMPERATURE, 1);
        String signal = PAGE_SIGNALS[kind - 3];
        int index = PAGE_INDEX[kind - 3];
        String unit = PerformancePage.values.temperatureUnit();
        temperatureCell(data.cell(0), index, "\u00b0F".equals(unit), PerformancePage.values.temperature(signal), unit, words, palette, true);
    }

    private static void temperatures(ThemeData data, ThemeData.Words words, ThemePalette palette) {
        data.begin(ThemeData.ROWS3, 3);
        String unit = PerformancePage.values.temperatureUnit();
        for (int i = 0; i < 3; i++) {
            ThemeData.Cell cell = data.cell(i);
            temperatureCell(cell, SUMMARY_INDEX[i], "\u00b0F".equals(unit), PerformancePage.values.temperature(SUMMARY_SIGNALS[i]), unit, words, palette, false);
            cell.label = ThemeKit.up(words, TEMP_NAMES[SUMMARY_INDEX[i]]);
            cell.note = cell.tag;
        }
        applyEngine(data, PerformancePage.values.temperature("oil"), unit, words);
    }

    /** Engine readiness line under the temperature rows, from the oil reading as shown; ready takes the in-range colour, the other words stay plain. */
    static void applyEngine(ThemeData data, String oilReading, String unit, ThemeData.Words words) {
        int engine = PerformanceValues.engineState(oilReading, unit);
        data.footer = engine < 0 ? "" : words.text(ENGINE_WORDS[engine]);
        data.footerColor = engine == 2 ? ThemePalette.OK : 0;
    }

    // ---- launch timer ----------------------------------------------------------------------------------------------

    /** Cell 0 is the run (time, status, progress between the segment speeds), cell 1 the best of the session. */
    private static void launch(LaunchTimer timer, ThemeData data, ThemeData.Words words, ThemePalette palette) {
        data.begin(ThemeData.LAUNCH, 2);
        applyLaunch(data, timer.status(), timer.tenths(), timer.bestTenths(), timer.progress(), timer.record(), (int) Math.round(timer.from), (int) Math.round(timer.target), words, palette);
    }

    /** The launch pages' data from the timer's state (the PC tests feed it without a timer). */
    static void applyLaunch(ThemeData data, LaunchTimer.Status status, int tenths, int bestTenths, double progress, boolean record, int from, int target, ThemeData.Words words, ThemePalette palette) {
        ThemeData.Cell run = data.cell(0), best = data.cell(1);
        boolean has = status != LaunchTimer.Status.NO_DATA;
        run.text = tenths < 0 ? "--" : LaunchTimer.format(tenths);
        run.unit = tenths < 0 ? "" : "s";
        run.value = has ? progress : Double.NaN;
        run.min = 0;
        run.max = 1;
        run.minText = ThemeKit.whole(from);
        run.maxText = ThemeKit.whole(target);
        run.tag = "";
        run.color = run.tagColor = 0;
        switch (status) {
            case NO_DATA: run.tag = words.text("tile.launch.noData"); run.tagColor = ThemePalette.CAPTION; break;
            case REVERSE: run.tag = words.text("tile.launch.reverse"); run.tagColor = ThemePalette.WARN; break;
            case STOP: run.tag = words.text("tile.launch.stop"); run.tagColor = ThemePalette.WARN; break;
            case BELOW: run.tag = launchBelow(words, from); run.tagColor = ThemePalette.WARN; break;
            case READY: run.tag = words.text("tile.launch.ready"); run.tagColor = ThemePalette.OK; break;
            case DONE:
                run.tag = words.text(record ? "tile.launch.newBest" : "tile.launch.done");
                run.color = run.tagColor = ThemePalette.FIXED_OK;
                break;
            default: break;
        }
        best.label = ThemeKit.up(words, "tile.launch.best");
        best.text = bestTenths < 0 ? "--" : LaunchTimer.format(bestTenths);
        best.unit = bestTenths < 0 ? "" : "s";
        best.value = Double.NaN;
    }

    /** The "below N first" line with the inputs it was built from: it is rebuilt when the language or the speed changes, not on every refresh. */
    private static volatile Object[] lastBelow = {"", -1, ""};

    private static String launchBelow(ThemeData.Words words, int from) {
        String format = words.text("tile.launch.below");
        Object[] last = lastBelow;
        if ((Integer) last[1] == from && format.equals(last[0])) return (String) last[2];
        String text;
        try {
            text = java.text.MessageFormat.format(format, Integer.toString(from));
        } catch (IllegalArgumentException malformed) {
            text = format;
        }
        lastBelow = new Object[] {format, from, text};
        return text;
    }

    // ---- levels, tyres ------------------------------------------------------------------------------------------

    private static void levels(Map<?, ?> feed, ThemeData data, ThemeData.Words words) {
        Double fuel = VehicleReadings.percentage(feed, "fuel"), soc = VehicleReadings.percentage(feed, "soc");
        String fuelAmount = VehicleReadings.remaining(feed, 0), socAmount = VehicleReadings.remaining(feed, 1);
        boolean second = soc != null || !"--".equals(socAmount);
        data.begin(second ? ThemeData.ROWS2 : ThemeData.SCALAR, second ? 2 : 1);
        for (int i = 0; i < (second ? 2 : 1); i++) {
            ThemeData.Cell cell = data.cell(i);
            Double level = i == 0 ? fuel : soc;
            cell.label = ThemeKit.up(words, i == 0 ? "tile.fuel" : "tile.battery");
            cell.value = level == null ? Double.NaN : level;
            cell.text = level == null ? "--" : ThemeKit.whole(Math.round(level));
            cell.unit = level == null ? "" : "%";
            cell.min = 0;
            cell.max = 100;
            String remaining = i == 0 ? fuelAmount : socAmount;
            cell.note = "--".equals(remaining) ? "" : remaining;
            if (!second) cell.tag = cell.note;
            if (level != null && level <= 15) cell.color = level <= 8 ? ThemePalette.HOT : ThemePalette.WARN;
            cell.minText = "0";
            cell.maxText = "100";
            ThemeKit.normal(cell);
            if (i == 0 && cell.color == ThemePalette.OK) cell.color = ThemePalette.FIXED_OK;
        }
    }

    private static void tyres(ThemeData data, ThemeData.Words words) {
        data.begin(ThemeData.TYRES, 4);
        PerformanceValues values = PerformancePage.values;
        for (int i = 0; i < 4; i++) {
            ThemeData.Cell cell = data.cell(i);
            String measured = values.tyre(i), target = values.tyreTarget(i);
            cell.label = ThemeKit.up(words, TYRE_KEYS[i]);
            cell.text = measured;
            cell.value = number(measured);
            double goal = number(target);
            cell.min = 0;
            cell.max = Double.isFinite(goal) && goal > 0 ? goal * 1.4 : Math.max(1, Double.isFinite(cell.value) ? cell.value * 1.4 : 1);
            if (Double.isFinite(goal) && goal > 0) cell.mark = goal;
            // Target as a small suffix after the figure ("2.1 / 2.4"); the unit stays next to the figure.
            boolean known = Double.isFinite(goal) && goal > 0 && !"--".equals(measured);
            cell.unit = "--".equals(measured) ? "" : values.tyreUnit(i);
            cell.note = known ? targetNote(target) : "";
            if (values.tyrePressureWarning(i)) cell.color = ThemePalette.WARN;
            ThemeKit.normal(cell);
        }
        data.footer = "";
    }

    /** "/ 2.4" for a target text; the last text and its note are kept, so a steady target builds nothing per refresh. */
    private static volatile String[] lastTarget = {"", ""};

    private static String targetNote(String target) {
        String[] last = lastTarget;
        if (last[0].equals(target)) return last[1];
        String note = "/ " + target;
        lastTarget = new String[] {target, note};
        return note;
    }

    // ---- g-meter, compass, altitude ----------------------------------------------------------------------------

    private static void gmeter(Map<?, ?> feed, ThemeData data, State state, long now) {
        data.begin(ThemeData.GMETER, 1);
        DialTileReadings reading = DialTileReadings.read(feed, 8);
        ThemeData.Cell cell = data.cell(0);
        cell.text = reading.valid ? reading.text : "--";
        cell.unit = reading.valid ? "g" : "";
        cell.value = reading.valid ? reading.value : Double.NaN;
        if (reading.valid) {
            // The standard dial turns its pointer by the angle, positive to the right, 0 at the top (acceleration).
            double a = Math.toRadians(reading.angle);
            data.lateral = reading.value * Math.sin(a);
            data.longitudinal = reading.value * Math.cos(a);
            data.lateralText = ThemeData.fixed(data.lateral, 2, ".");
            data.longitudinalText = ThemeData.fixed(data.longitudinal, 2, ".");
            if (-data.lateral >= state.peakLeft || now - state.peakLeftAt > 2000) {
                state.peakLeft = Math.max(0, -data.lateral);
                state.peakLeftAt = now;
            }
            if (data.lateral >= state.peakRight || now - state.peakRightAt > 2000) {
                state.peakRight = Math.max(0, data.lateral);
                state.peakRightAt = now;
            }
        }
        // Peaks belong to a reading: after the signal is lost there is nothing to hold (no data, no marks).
        data.peakLeft = reading.valid ? state.peakLeft : 0;
        data.peakRight = reading.valid ? state.peakRight : 0;
    }

    private static void compass(Map<?, ?> feed, ThemeData data) {
        data.begin(ThemeData.COMPASS, 1);
        DialTileReadings reading = DialTileReadings.read(feed, 12);
        if (!reading.valid) return;
        double heading = ((reading.value % 360) + 360) % 360;
        data.heading = heading;
        data.headingText = reading.text;
        data.headingWord = COMPASS_WORDS[(int) Math.floor((heading + 22.5) / 45) % 8];
    }

    private static void altitude(Map<?, ?> feed, ThemeData data) {
        data.begin(ThemeData.ALTITUDE, 1);
        DialTileReadings reading = DialTileReadings.read(feed, 10);
        ThemeData.Cell cell = data.cell(0);
        cell.value = reading.valid ? reading.value : Double.NaN;
        cell.text = reading.valid ? reading.text : "--";
        cell.unit = reading.valid ? reading.unit : "";
    }

    // ---- shift light, clock, audio, monitor --------------------------------------------------------------------

    private static void shift(Map<?, ?> feed, PerformancePage.PerformanceItem item, ThemeData data, ThemeData.Words words) {
        data.begin(ThemeData.SHIFT, 1);
        VehicleReadings.Dial rpm = VehicleReadings.dial(feed, VehicleReadings.ENGINE_SPEED);
        VehicleReadings.Dial speed = VehicleReadings.dial(feed, TileThemeSettings.shiftSpeedKind());
        ThemeData.Cell cell = data.cell(0);
        cell.value = rpm.valid ? rpm.value : Double.NaN;
        cell.text = rpm.valid ? rpm.text : "--";
        cell.unit = rpm.valid ? "rpm" : "";
        cell.min = 0;
        cell.max = VehicleReadings.RPM_MAX;
        cell.minText = "0";
        cell.maxText = RPM_TOP;
        data.speedText = speed.valid ? speed.text : "--";
        data.speedUnit = speed.valid ? speed.unit : "";
        data.redline = (double) VehicleReadings.RPM_REDLINE / VehicleReadings.RPM_MAX;
        data.stage = item.shiftStage == ShiftCue.Stage.RED ? 2 : item.shiftStage == ShiftCue.Stage.YELLOW ? 1 : 0;
        if (data.stage == 2) data.cue = words.text("theme.shift");
    }

    private static void clock(ThemeData data, State state, long now) {
        data.begin(ThemeData.CLOCK, 0);
        if (state.clockPoll < 0 || now - state.clockPoll >= 1000) {
            state.clockPoll = now;
            state.clockSecond = NavTileGuidance.carClockSecond();
        }
        int second = state.clockSecond;
        if (second != state.cachedSecond) {
            applyClock(data, second);
            state.cachedSecond = second;
            state.cachedText = data.clockText;
            state.cachedSeconds = data.clockSeconds;
        } else {
            data.clockSecond = second;
            data.clockText = state.cachedText;
            data.clockSeconds = state.cachedSeconds;
        }
    }

    static void applyClock(ThemeData data, int second) {
        data.clockSecond = second;
        if (second < 0) return;
        data.clockText = String.format(java.util.Locale.ROOT, "%02d:%02d", second / 3600 % 24, second / 60 % 60);
        data.clockSeconds = String.format(java.util.Locale.ROOT, "%02d", second % 60);
    }

    private static void vu(ThemeData data, ThemeData.Words words) {
        data.begin(ThemeData.VU, 2);
        double[] samples = PlaybackFeed.latest();
        data.available = samples != null;
        applyVu(data, samples, words);
    }

    static void applyVu(ThemeData data, double[] samples, ThemeData.Words words) {
        data.available = samples != null;
        for (int i = 0; i < 2; i++) {
            ThemeData.Cell cell = data.cell(i);
            cell.label = i == 0 ? "L" : "R";
            cell.min = -40;
            cell.max = 0;
            cell.value = samples == null || !Double.isFinite(samples[i]) ? Double.NaN : Math.max(-40, Math.min(0, samples[i]));
            cell.text = "";
        }
        data.footer = samples == null ? words.text("theme.noSignal") : "";
    }

    private static void spectrum(ThemeData data, ThemeData.Words words) {
        data.begin(ThemeData.SPECTRUM, 0);
        applySpectrum(data, PlaybackFeed.latest(), words);
    }

    static void applySpectrum(ThemeData data, double[] samples, ThemeData.Words words) {
        data.bandsValid = samples != null && samples.length >= 2 + ThemeData.BANDS_COUNT;
        for (int i = 0; i < ThemeData.BANDS_COUNT; i++)
            data.bands[i] = data.bandsValid ? Math.max(0, Math.min(1, (samples[i + 2] + 65) / 65)) : 0;
        data.footer = data.bandsValid ? "" : words.text("theme.noSignal");
    }

    private static void monitor(ThemeData data, ThemeData.Words words) {
        data.begin(ThemeData.MONITOR, 4);
        applyMonitor(data, HmiMonitorPage.latestSnapshot(), words);
    }

    /** The last footer text with the inputs it was built from: the uptime changes once a second, not on every refresh. */
    private static volatile Object[] lastFooter = {"", -1L, ""};

    private static String uptimeFooter(String label, long s) {
        Object[] last = lastFooter;
        if ((Long) last[1] == s && label.equals(last[0])) return (String) last[2];
        String text = label + "  " + String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
        lastFooter = new Object[] {label, s, text};
        return text;
    }

    static void applyMonitor(ThemeData data, HmiMonitorReadings.Snapshot snapshot, ThemeData.Words words) {
        for (int i = 0; i < 4; i++) {
            double value = i == 0 ? snapshot.cpu : i == 1 ? snapshot.memory : i == 2 ? snapshot.storage : snapshot.heap;
            ThemeData.Cell cell = data.cell(i);
            cell.label = ThemeKit.up(words, MONITOR_KEYS[i]);
            cell.value = Double.isFinite(value) ? value : Double.NaN;
            cell.text = Double.isFinite(value) ? ThemeKit.whole(Math.round(value)) : "--";
            cell.unit = Double.isFinite(value) ? "%" : "";
            cell.min = 0;
            cell.max = 100;
            if (Double.isFinite(value) && value >= 90) cell.color = ThemePalette.HOT;
            else if (Double.isFinite(value) && value >= 75) cell.color = ThemePalette.WARN;
            ThemeKit.normal(cell);
        }
        data.footer = snapshot.uptimeSeconds < 0 ? "" : uptimeFooter(words.text("tile.monitor.uptime"), snapshot.uptimeSeconds);
    }
}
