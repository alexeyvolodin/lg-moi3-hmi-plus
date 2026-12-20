package moi3.performance;

/**
 * Plain shape data of one themed tile page: flat triangle strips grouped by colour plus positioned text labels.
 * No MIB types here, so the same scene is drawn by the car adapter (ThemePanel) and by the PC preview harness.
 * Buffers are reused between builds.
 */
final class ThemeScene {
    static final int LEFT = 0, CENTER = 1, RIGHT = 2;
    /** Most labels any layout draws. */
    static final int MAX_LABELS = 24;
    static final int MAX_LAYERS = 24;
    /** Largest and smallest label size, and the step fitted sizes are rounded to (a few fonts only, so the font cache stays small). */
    static final int MAX_SIZE = 200, MIN_SIZE = 8, SIZE_STEP = 2;
    static final String FONT = "SeatBcn-Web-Regular.ttf";
    /** SeatBcn-Web-Regular vertical metrics, as a fraction of the font size. */
    static final float ASCENT = 0.93f, DESCENT = 0.22f;
    /** Advance widths of SeatBcn-Web-Regular for chars 32..255, per mille of the font size. */
    private static final short[] ADVANCE = {
        220, 254, 355, 793, 700, 870, 718, 204, 352, 352, 557, 559, 235, 427, 234, 442,
        685, 380, 558, 580, 630, 611, 650, 525, 630, 650, 234, 235, 555, 559, 555, 559,
        1027, 625, 605, 745, 755, 555, 515, 800, 660, 226, 455, 600, 490, 860, 690, 840,
        625, 840, 625, 635, 590, 670, 615, 975, 585, 588, 545, 381, 442, 381, 503, 610,
        340, 620, 620, 515, 620, 584, 325, 620, 570, 215, 231, 490, 265, 860, 570, 600,
        620, 615, 355, 470, 339, 558, 507, 786, 475, 507, 437, 446, 326, 446, 590, 600,
        600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600,
        600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600, 600,
        220, 254, 597, 626, 721, 700, 326, 601, 402, 977, 498, 480, 617, 427, 702, 375,
        417, 559, 438, 430, 340, 595, 760, 234, 285, 313, 494, 480, 950, 900, 1020, 559,
        625, 625, 625, 625, 625, 625, 940, 745, 555, 555, 555, 555, 226, 226, 226, 226,
        795, 690, 840, 840, 840, 840, 840, 520, 840, 670, 670, 670, 670, 588, 625, 563,
        620, 620, 620, 620, 620, 620, 925, 515, 584, 584, 584, 584, 215, 215, 215, 215,
        612, 570, 600, 600, 600, 600, 600, 559, 600, 558, 558, 558, 558, 507, 620, 507
    };

    final float[][] vertices = new float[MAX_LAYERS][];
    final int[] used = new int[MAX_LAYERS];
    final int[] colors = new int[MAX_LAYERS];
    int layers;
    private int floor;
    final Label[] labels = new Label[MAX_LABELS];
    int labelCount;
    /** Labels refused because the pool was full (a layout must keep this at 0). */
    int dropped;
    /** Maps the state role colours of the pages to what is drawn (Accent state colours); null draws them as they are. */
    private ThemePalette roles;

    ThemeScene() {
        for (int i = 0; i < MAX_LABELS; i++) labels[i] = new Label();
    }

    void roles(ThemePalette palette) {
        roles = palette;
    }

    /** The colour drawn for a colour a layout asks for. */
    int shown(int color) {
        if (roles == null) return color == ThemePalette.FIXED_OK ? ThemePalette.OK : color; // never draw the fixed-green token transparent
        return roles.shown(color);
    }

    void reset() {
        for (int i = 0; i < layers; i++) used[i] = 0;
        layers = 0;
        floor = 0;
        labelCount = 0;
        dropped = 0;
    }

    static float width(String text, float size) {
        int sum = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            sum += c >= ' ' && c < 256 ? ADVANCE[c - 32] : c == '\u2014' ? 882 : c == '\u2013' ? 577 : 600;
        }
        return sum * size / 1000f;
    }

    /** Vertical centre of the line box of a baseline, matching a vertically centred TextArea. */
    static float lineCenter(float baseline, float size) {
        return baseline - (ASCENT - DESCENT) * size / 2f;
    }

    static int lineHeight(float size) {
        return (int) Math.ceil((ASCENT + DESCENT) * size) + 6;
    }

    /** Label size in px: finite, within MIN_SIZE..MAX_SIZE. */
    static int clampSize(float size) {
        if (!(size >= MIN_SIZE)) return MIN_SIZE;
        return size > MAX_SIZE ? MAX_SIZE : Math.round(size);
    }

    /**
     * A fitted size, rounded down (the label never grows past its measured box): to whole px below 24 px and to even
     * px from there on, never below MIN_SIZE. A few fonts only, so the font cache stays small.
     */
    static int quantise(float size) {
        if (!(size >= MIN_SIZE)) return MIN_SIZE;
        int px = (int) Math.floor(Math.min(size, MAX_SIZE));
        return px < 24 ? px : px / SIZE_STEP * SIZE_STEP;
    }

    void text(String text, float x, float baseline, float size, int align, int argb) {
        if (text == null || text.length() == 0) return;
        if (labelCount >= MAX_LABELS) {
            dropped++;
            return;
        }
        Label label = labels[labelCount++];
        label.text = text;
        label.x = x;
        label.base = baseline;
        label.size = clampSize(size);
        label.align = align;
        label.argb = shown(argb);
    }

    /** A number with a smaller unit after it; the pair ends at x (RIGHT), starts at x (LEFT) or is centred on x. */
    void numberUnit(String number, String unit, float x, float baseline, float numberSize, float unitSize, int align, int numberColor, int unitColor) {
        float gap = Math.max(4f, unitSize * 0.42f);
        float unitWidth = unit != null && unit.length() > 0 ? width(unit, unitSize) + gap : 0f;
        float numberWidth = width(number, numberSize);
        float end = align == RIGHT ? x : align == LEFT ? x + numberWidth + unitWidth : x + (numberWidth + unitWidth) / 2f;
        text(number, end - unitWidth, baseline, numberSize, RIGHT, numberColor);
        if (unitWidth > 0f) text(unit, end - unitWidth + gap, baseline, unitSize, LEFT, unitColor);
    }

    /**
     * Maps the whole scene: x' = x * scale + y * shear + tx, y' = y * scale + ty. Label anchors move the same way and
     * font sizes scale with the factor (rounded down, see quantise).
     */
    void transform(float scale, float shear, float tx, float ty) {
        for (int layer = 0; layer < layers; layer++) {
            float[] v = vertices[layer];
            int n = used[layer];
            for (int i = 0; i < n; i += 2) {
                float y = v[i + 1];
                v[i] = v[i] * scale + y * shear + tx;
                v[i + 1] = y * scale + ty;
            }
        }
        for (int i = 0; i < labelCount; i++) {
            Label label = labels[i];
            label.x = label.x * scale + label.base * shear + tx;
            label.base = label.base * scale + ty;
            label.size = quantise(label.size * scale);
        }
    }

    /** Shapes added after this call are drawn above everything added before it, even when colours repeat. */
    void layerBreak() {
        floor = layers;
    }

    private int layer(int role) {
        int color = shown(role);
        for (int i = floor; i < layers; i++) if (colors[i] == color) return i;
        if (layers == MAX_LAYERS) return MAX_LAYERS - 1;
        int index = layers++;
        colors[index] = color;
        used[index] = 0;
        if (vertices[index] == null) vertices[index] = new float[256];
        return index;
    }

    private void put(int layer, float x, float y) {
        float[] v = vertices[layer];
        int n = used[layer];
        if (n + 2 > v.length) {
            float[] grown = new float[v.length * 2];
            System.arraycopy(v, 0, grown, 0, n);
            vertices[layer] = grown;
            v = grown;
        }
        v[n] = x;
        v[n + 1] = y;
        used[layer] = n + 2;
    }

    /** Starts a new primitive in the layer's strip, joining it to the previous one with degenerate triangles. */
    private void join(int layer, float x, float y) {
        int n = used[layer];
        if (n > 0) {
            float[] v = vertices[layer];
            put(layer, v[n - 2], v[n - 1]);
            put(layer, x, y);
        }
    }

    void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int color) {
        int layer = layer(color);
        join(layer, x1, y1);
        put(layer, x1, y1);
        put(layer, x2, y2);
        put(layer, x3, y3);
        put(layer, x4, y4);
    }

    void rect(float x, float y, float w, float h, int color) {
        if (w > 0f && h > 0f) quad(x, y, x, y + h, x + w, y, x + w, y + h, color);
    }

    void triangle(float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        int layer = layer(color);
        join(layer, x1, y1);
        put(layer, x1, y1);
        put(layer, x2, y2);
        put(layer, x3, y3);
    }

    void line(float x1, float y1, float x2, float y2, float width, int color) {
        float dx = x2 - x1, dy = y2 - y1;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length > 0f) {
            float nx = -dy / length * width / 2f, ny = dx / length * width / 2f;
            quad(x1 + nx, y1 + ny, x1 - nx, y1 - ny, x2 + nx, y2 + ny, x2 - nx, y2 - ny, color);
        }
    }

    /** Radial line at angle a (degrees, 0 = up, clockwise) from radius r0 to r1. */
    void radial(float cx, float cy, float angle, float r0, float r1, float width, int color) {
        double a = Math.toRadians(angle);
        float s = (float) Math.sin(a), c = (float) -Math.cos(a);
        line(cx + r0 * s, cy + r0 * c, cx + r1 * s, cy + r1 * c, width, color);
    }

    /** Most steps one arc is split into (a full circle needs 120). */
    static final int MAX_ARC_STEPS = 240;

    /** Ring segment between radii r0 < r1 from angle a0 to a1 (degrees, 0 = up, clockwise). */
    void arc(float cx, float cy, float r0, float r1, float a0, float a1, int color) {
        if (!(a1 - a0 >= 0.05f) || Float.isInfinite(a0) || Float.isInfinite(a1) || !(cx == cx) || !(cy == cy) || !(r0 == r0) || !(r1 == r1)) return;
        int layer = layer(color);
        int steps = Math.min(MAX_ARC_STEPS, Math.max(1, (int) Math.ceil((a1 - a0) / 3f)));
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(a0 + (a1 - a0) * i / steps);
            float s = (float) Math.sin(a), c = (float) -Math.cos(a);
            if (i == 0) join(layer, cx + r0 * s, cy + r0 * c);
            put(layer, cx + r0 * s, cy + r0 * c);
            put(layer, cx + r1 * s, cy + r1 * c);
        }
    }

    /** True when every coordinate is a finite number and no label was refused. */
    boolean finite() {
        for (int layer = 0; layer < layers; layer++) {
            float[] v = vertices[layer];
            for (int i = 0; i < used[layer]; i++) if (Float.isNaN(v[i]) || Float.isInfinite(v[i])) return false;
        }
        for (int i = 0; i < labelCount; i++) {
            Label label = labels[i];
            if (Float.isNaN(label.x) || Float.isInfinite(label.x) || Float.isNaN(label.base) || Float.isInfinite(label.base)) return false;
        }
        return dropped == 0;
    }

    /** True when every vertex and label anchor lies inside the item, give or take slack px (a runaway layout is not). */
    boolean within(float width, float height, float slack) {
        for (int layer = 0; layer < layers; layer++) {
            float[] v = vertices[layer];
            for (int i = 0; i + 1 < used[layer]; i += 2)
                if (v[i] < -slack || v[i] > width + slack || v[i + 1] < -slack || v[i + 1] > height + slack) return false;
        }
        for (int i = 0; i < labelCount; i++) {
            Label label = labels[i];
            if (label.x < -slack || label.x > width + slack || label.base < -slack || label.base > height + slack) return false;
        }
        return true;
    }

    static final class Label {
        String text = "";
        float x, base;
        int size, align, argb;
    }
}
