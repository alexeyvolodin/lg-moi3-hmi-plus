package moi3.performance;

/**
 * Colours of the optional tile theme: neutral text and track tones, state colours and a four-step ramp selected by
 * the resolved pointer colour. The pages and the layouts name a state by one of
 * four role colours: blue cold, green in range, amber warning, red too hot or critical. What is drawn for a role depends
 * on the "State colours" setting:
 * <ul>
 * <li>Traffic light (default): the role colours as they are.</li>
 * <li>Accent: "in range" is drawn in the accent colour, the warning in a more yellow amber ({@link #WARN_ACCENT}), the
 * alarm stays red and cold stays blue. The state word is always printed. An accent that cannot be told apart from the
 * other three states, that has too little contrast to the tile or that would hide the pointer mark is not used for "in
 * range": the Traffic light green ({@link #OK}) is used instead. Some roles always use green ({@link #FIXED_OK}).</li>
 * </ul>
 */
final class ThemePalette {
    static final int TEXT = 0xFFECEBE6;
    /** Neutral fill and mark colour (zero marks, hour ticks, the moderate consumption band without an accent). Not for text: see {@link #CAPTION}. */
    static final int DIM = 0xFF8D8D96;
    static final int FAINT = 0xFF8A8A94;
    /** Secondary text (labels, units, captions, axis ends): at least 7:1 on the tile, still clearly below {@link #TEXT}. */
    static final int CAPTION = 0xFFB8B8C2;
    /** The same text of a gauge without a reading: one step dimmer, still at least 7:1 on the tile. */
    static final int CAPTION_NO_DATA = 0xFFA8A8B2;
    static final int TRACK = 0xFF30303A;
    static final int WARN = 0xFFFFC23D;
    static final int HOT = 0xFFFF4D3D;
    static final int COOL = 0xFF5AA9FF;
    static final int OK = 0xFF6FCF97;
    /** Role token resolved to opaque green in either state colour mode. */
    static final int FIXED_OK = OK & 0xFFFFFF;
    /** Warning in Accent mode: more yellow than {@link #WARN}, clearly apart from the orange and Cupra pointer colours. */
    static final int WARN_ACCENT = 0xFFFFCB2E;
    /** Smallest CIE76 distance between "in range" and each of warning, alarm and cold. */
    static final float MIN_DISTANCE = 30f;
    /** Smallest contrast ratios of "in range" to the track and to the pointer mark. */
    static final float MIN_TRACK_CONTRAST = 3f, MIN_MARK_CONTRAST = 1.4f;

    /** Accent, light accent, mid accent and dark accent (ARGB). */
    int accent, light, mid, dark;
    /** What the roles "in range" and "warning" are drawn as; the roles themselves in Traffic light. Alarm and cold never change. */
    int ok = OK, warn = WARN;
    /** Moderate consumption uses the safe accent or the neutral fill colour in either mode. */
    int consumptionAccent = DIM;
    private boolean accentStates;
    private int pointer;

    ThemePalette() {
        set(0xFFFF8A00);
    }

    /** Traffic light states. */
    void set(int argb) {
        set(argb, false);
    }

    /** True when the states are drawn in the accent scheme. */
    boolean accentStates() {
        return accentStates;
    }

    /** Selects a ramp for the resolved pointer colour (the alpha is ignored) and sets the state colours. */
    void set(int argb, boolean accentStates) {
        int rgb = argb | 0xFF000000;
        if (pointer == rgb && this.accentStates == accentStates) return;
        pointer = rgb;
        this.accentStates = accentStates;
        switch (pointer) {
            case 0xFFFF140A: accent = 0xFFE5392F; light = 0xFFFF8F82; mid = 0xFF94241D; dark = 0xFF35120F; break;
            case 0xFFF76120: accent = 0xFFF26A1B; light = 0xFFFFB27A; mid = 0xFF9A4412; dark = 0xFF361A08; break;
            case 0xFFFFFFFF: accent = 0xFFE9E8E3; light = 0xFFFFFFFF; mid = 0xFF8F8F8C; dark = 0xFF2B2B2D; break;
            case 0xFF2E8BFF: accent = 0xFF3F8CFF; light = 0xFF9CC8FF; mid = 0xFF2A5FB3; dark = 0xFF11203A; break;
            case 0xFFB87333: accent = 0xFFCF7A3B; light = 0xFFF6BD8A; mid = 0xFF8D5226; dark = 0xFF2E1C10; break;
            default:
                accent = rgb;
                light = mix(rgb, 0xFFFFFFFF, 0.55f);
                mid = mix(rgb, 0xFF000000, 0.32f);
                dark = mix(rgb, 0xFF000000, 0.78f);
        }
        accent = visible(accent, 0xFFFFFFFF);
        light = visible(light, 0xFFFFFFFF);
        mid = visible(mid, accent);
        int safeAccent = accentOk(accent, 0);
        ok = accentStates && safeAccent != 0 ? safeAccent : OK;
        warn = accentStates ? WARN_ACCENT : WARN;
        consumptionAccent = safeAccent != 0 ? safeAccent : DIM;
    }

    /** What is drawn for a role colour; every other colour is drawn as it is. */
    int shown(int color) {
        if (color == FIXED_OK) return OK;
        if (!accentStates) return color;
        return color == OK ? ok : color == WARN ? warn : color;
    }

    /** "In range" in Accent mode: the accent when it is usable, else the Traffic light green. */
    static int accentOk(int argb) {
        return accentOk(argb, OK);
    }

    private static int accentOk(int argb, int fallback) {
        int rgb = 0xFF000000 | argb;
        boolean apart = distance(rgb, WARN_ACCENT) >= MIN_DISTANCE && distance(rgb, HOT) >= MIN_DISTANCE && distance(rgb, COOL) >= MIN_DISTANCE;
        boolean seen = contrast(rgb, TRACK) >= MIN_TRACK_CONTRAST && contrast(rgb, TEXT) >= MIN_MARK_CONTRAST;
        return apart && seen ? rgb : fallback;
    }

    /** Lifts a fill just enough to stand out against the track. Only visible ramp steps need this. */
    private static int visible(int color, int target) {
        if (contrast(color, TRACK) >= MIN_TRACK_CONTRAST) return color;
        float low = 0f, high = 1f;
        for (int i = 0; i < 12; i++) {
            float amount = (low + high) / 2f;
            if (contrast(mix(color, target, amount), TRACK) >= MIN_TRACK_CONTRAST) high = amount;
            else low = amount;
        }
        return mix(color, target, high);
    }

    /** CIE76 colour difference between two opaque sRGB colours. */
    static float distance(int a, int b) {
        float[] x = lab(a), y = lab(b);
        return (float) Math.sqrt((x[0] - y[0]) * (x[0] - y[0]) + (x[1] - y[1]) * (x[1] - y[1]) + (x[2] - y[2]) * (x[2] - y[2]));
    }

    /** WCAG contrast ratio of two opaque sRGB colours (1 to 21). */
    static float contrast(int a, int b) {
        float x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05f) / (Math.min(x, y) + 0.05f);
    }

    private static float channel(int c) {
        float v = c / 255f;
        return v <= 0.04045f ? v / 12.92f : (float) Math.pow((v + 0.055f) / 1.055f, 2.4);
    }

    private static float luminance(int argb) {
        return 0.2126f * channel(argb >> 16 & 0xFF) + 0.7152f * channel(argb >> 8 & 0xFF) + 0.0722f * channel(argb & 0xFF);
    }

    private static float[] lab(int argb) {
        float r = channel(argb >> 16 & 0xFF), g = channel(argb >> 8 & 0xFF), b = channel(argb & 0xFF);
        float x = f((0.4124f * r + 0.3576f * g + 0.1805f * b) / 0.95047f);
        float y = f(0.2126f * r + 0.7152f * g + 0.0722f * b);
        float z = f((0.0193f * r + 0.1192f * g + 0.9505f * b) / 1.08883f);
        return new float[]{116f * y - 16f, 500f * (x - y), 200f * (y - z)};
    }

    private static float f(float t) {
        return t > 216f / 24389f ? (float) Math.cbrt(t) : (24389f / 27f * t + 16f) / 116f;
    }

    /** A dark plate of a state colour: the colour at the given strength over the near-black tile. */
    static int tint(int color, float strength) {
        int r = 11 + Math.round(((color >> 16 & 0xFF) - 11) * strength);
        int g = 11 + Math.round(((color >> 8 & 0xFF) - 11) * strength);
        int b = 11 + Math.round(((color & 0xFF) - 11) * strength);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int mix(int color, int target, float amount) {
        int r = blend(color >> 16 & 0xFF, target >> 16 & 0xFF, amount);
        int g = blend(color >> 8 & 0xFF, target >> 8 & 0xFF, amount);
        int b = blend(color & 0xFF, target & 0xFF, amount);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int blend(int from, int to, float amount) {
        return Math.round(from + (to - from) * amount);
    }
}
