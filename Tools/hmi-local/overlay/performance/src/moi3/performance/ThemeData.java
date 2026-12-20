package moi3.performance;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * One reading prepared for the themed layouts (reused between refreshes). Texts are already formatted and localised;
 * numbers drive the geometry. Unavailable values are NaN and show "--" like the standard pages.
 */
final class ThemeData {
    // Layout ids. They are also the index into ThemeProfile.
    static final int SCALAR = 0, TEMPERATURE = 1, ROWS2 = 2, ROWS3 = 3, ROWS4 = 4, TYRES = 5, GMETER = 6, COMPASS = 7,
        ALTITUDE = 8, CLOCK = 9, VU = 10, SPECTRUM = 11, SHIFT = 12, MONITOR = 13, LAUNCH = 14;
    static final int LAYOUTS = 15;
    static final int BANDS_COUNT = 12;

    /** Words of the tile-runtime catalogue (the car uses TileText, the preview a loaded catalogue). */
    interface Words {
        String text(String key);
    }

    /** One gauge: a caption, a figure with its unit, a position on an axis and optional marks. */
    static final class Cell {
        String label = "", text = "--", unit = "", note = "", tag = "";
        double value = Double.NaN, min, max = 1, peak = Double.NaN, mark = Double.NaN, idealLow = Double.NaN, idealHigh = Double.NaN;
        boolean signed, reversed, consumptionBands;
        /** The gauge has a state (tyre pressure, level, temperature): its target mark and fill never use the accent colour. */
        boolean state;
        /** State colour of the fill (0 = the normal accent ramp) and of the tag text. */
        int color, tagColor;
        String minText = "", maxText = "";

        void clear() {
            label = text = unit = note = tag = minText = maxText = "";
            text = "--";
            value = peak = mark = idealLow = idealHigh = Double.NaN;
            min = 0;
            max = 1;
            signed = reversed = state = consumptionBands = false;
            color = tagColor = 0;
        }

        long signature() {
            long h = mix(0x243F6A8885A308D3L, label);
            h = mix(h, text);
            h = mix(h, unit);
            h = mix(h, note);
            h = mix(h, tag);
            h = mix(h, minText);
            h = mix(h, maxText);
            h = mix(h, value);
            h = mix(h, min);
            h = mix(h, max);
            h = mix(h, peak);
            h = mix(h, mark);
            h = mix(h, idealLow);
            h = mix(h, idealHigh);
            h = mix(h, (signed ? 1 : 0) + (reversed ? 2 : 0) + (state ? 4 : 0) + (consumptionBands ? 8 : 0));
            h = mix(h, color);
            h = mix(h, tagColor);
            return h;
        }

        boolean present() {
            return Double.isFinite(value);
        }
    }

    int layout;
    final Cell[] cells = {new Cell(), new Cell(), new Cell(), new Cell()};
    int cellCount;
    boolean showScale = true, showMax = true;
    /** Line under the gauges (uptime, engine readiness) and its colour (0 = the caption colour). */
    String footer = "";
    int footerColor;
    // G-meter: lateral (right positive on screen), longitudinal (acceleration positive), peaks to either side.
    double lateral = Double.NaN, longitudinal = Double.NaN, peakLeft, peakRight;
    String lateralText = "--", longitudinalText = "--", steeringText = "";
    // Compass heading in degrees (0 = north) and its readout.
    double heading = Double.NaN;
    String headingText = "--", headingWord = "";
    // Clock: seconds of the day, -1 when unknown.
    int clockSecond = -1;
    String clockText = "--:--", clockSeconds = "";
    // Spectrum bands 0..1, Shift light: speed readout and redline fraction.
    final double[] bands = new double[BANDS_COUNT];
    boolean bandsValid;
    String speedText = "--", speedUnit = "";
    double redline = 0.8125;
    /** 0 normal, 1 warning, 2 red (shift light). */
    int stage;
    boolean available = true;
    /** Shift light: the cue word shown at the red stage. */
    String cue = "";

    /** A hash of everything the layouts read: equal data gives an equal value, so an unchanged tick can skip the rebuild. */
    long signature() {
        long h = mix(0x13198A2E03707344L, layout);
        h = mix(h, cellCount);
        for (int i = 0; i < cellCount; i++) h = mix(h, cells[i].signature());
        h = mix(h, (showScale ? 1 : 0) + (showMax ? 2 : 0) + (bandsValid ? 4 : 0) + (available ? 8 : 0));
        h = mix(h, footer);
        h = mix(h, footerColor);
        h = mix(h, lateral);
        h = mix(h, longitudinal);
        h = mix(h, peakLeft);
        h = mix(h, peakRight);
        h = mix(h, lateralText);
        h = mix(h, longitudinalText);
        h = mix(h, steeringText);
        h = mix(h, heading);
        h = mix(h, headingText);
        h = mix(h, headingWord);
        h = mix(h, clockSecond);
        h = mix(h, clockText);
        h = mix(h, clockSeconds);
        for (int i = 0; i < BANDS_COUNT; i++) h = mix(h, bands[i]);
        h = mix(h, speedText);
        h = mix(h, speedUnit);
        h = mix(h, redline);
        h = mix(h, stage);
        h = mix(h, cue);
        return h;
    }

    Cell cell(int index) {
        return cells[index];
    }

    /** Resets the data for a new layout with n gauges (all cleared). */
    void begin(int layout, int count) {
        this.layout = layout;
        cellCount = count;
        for (Cell cell : cells) cell.clear();
        footer = "";
        footerColor = 0;
        lateral = longitudinal = heading = Double.NaN;
        lateralText = longitudinalText = headingText = "--";
        steeringText = headingWord = "";
        clockSecond = -1;
        clockText = "--:--";
        clockSeconds = "";
        bandsValid = false;
        java.util.Arrays.fill(bands, 0);
        speedText = "--";
        speedUnit = "";
        stage = 0;
        cue = "";
        available = true;
        peakLeft = peakRight = 0;
    }

    private static final long[] POWERS = {1L, 10L, 100L, 1000L, 10000L, 100000L, 1000000L};

    /**
     * Folds one value into a 64-bit signature (multiply, xor-shift, multiply): every input bit reaches every output bit,
     * so two different pages do not collide the way a plain x31 sum can.
     */
    static long mix(long h, long x) {
        h ^= x * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return h;
    }

    /** A 64-bit hash of the characters (FNV-1a), so two texts that share a 32-bit String hash still differ. */
    static long mix(long h, String text) {
        long t = 0xCBF29CE484222325L;
        for (int i = 0, n = text.length(); i < n; i++) t = (t ^ text.charAt(i)) * 0x100000001B3L;
        return mix(h, t ^ text.length());
    }

    static long mix(long h, double x) {
        return mix(h, Double.doubleToLongBits(x));
    }

    /**
     * The value with a fixed number of decimals, rounded half up on its decimal digits like BigDecimal.valueOf does, without
     * building BigDecimal objects (this runs for every refresh of the G-meter). A negative zero shows no sign.
     */
    static String fixed(double value, int decimals, String separator) {
        if (!Double.isFinite(value)) return "--";
        if (decimals < 0 || decimals >= POWERS.length || Math.abs(value) >= 1e9) return fixedExact(value, decimals, separator);
        long power = POWERS[decimals];
        double scaled = Math.abs(value) * power;
        // The product carries a relative error of about 1e-16; the nudge (a few times that) stands in for the exact decimal digits:
        // 2.675 * 100 is 267.49999999999994 in binary, while the value is 2.675 in decimal.
        long units = (long) Math.floor(scaled + 0.5 + scaled * 8e-16);
        StringBuilder text = new StringBuilder(16);
        if (value < 0 && units != 0) text.append('-');
        text.append(units / power);
        if (decimals > 0) {
            text.append(separator);
            String fraction = Long.toString(units % power);
            for (int i = fraction.length(); i < decimals; i++) text.append('0');
            text.append(fraction);
        }
        return text.toString();
    }

    private static String fixedExact(double value, int decimals, String separator) {
        String text = BigDecimal.valueOf(value).setScale(Math.max(0, decimals), RoundingMode.HALF_UP).toPlainString();
        if (text.startsWith("-") && Double.parseDouble(text) == 0.0) text = text.substring(1);
        return ".".equals(separator) ? text : text.replace(".", separator);
    }
}
