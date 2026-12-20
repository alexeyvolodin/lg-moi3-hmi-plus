package moi3.performance;

/**
 * Fits a scene built for the design tile (width x 500, content y 124..480) into the real, leaning tile. The tiles are
 * parallelograms: the art edges lean about 0.217 px per px (top further right), the outer edges of the first and last
 * slot are the screen edge, the page-indicator dots run along the right edge, and nothing is clipped, so anything
 * outside spills into the neighbour or off the screen. The geometry is in the view frame V (x from the tile's
 * screen-left, y as in the item), measured from the tile art alpha edge and the factory page-dot container
 * (x per slot, y 489, rotated -77.5 degrees, -90 degrees in the last slot); display 0 draws its art 105 px left of
 * the screen and its canvas 18 px left of the view (the gate's -18 shift).
 *
 * compute() returns a uniform scale plus an optional shear (Bars follow the lean, Ring stays upright) and
 * offsets, chosen so that the measured extent of the layout (ThemeProfile) stays inside the slot's safe area.
 * Pure arithmetic, no allocation, no MIB types.
 */
final class ThemeFit {
    static final int DESIGN_HEIGHT = 500;
    static final int DESIGN_TOP = 120;
    static final float DY0 = 124f, DY1 = 480f, YC = 302f;
    static final int BANDS = 9;
    static final float BOTTOM = 20f;
    static final float TITLE_GAP = 4f;
    /** Clearance from the art edge / screen edge on the left and right, and from the page-dot column. */
    static final float MARGIN_LEFT = 20f, MARGIN_RIGHT = 16f, MARGIN_DOTS = 10f;
    /** Smallest scale the fit may use; the layouts are tested never to need it. */
    static final float MIN_SCALE = 0.55f;
    /** Per display slot 0..5: left edge, right edge and dot-column left line as a + b * y (view frame V). */
    static final float[] LEFT_A = {0f, 108.3f, 107.3f, 107.3f, 108.3f, 108.3f};
    static final float[] LEFT_B = {0f, -0.2174f, -0.2174f, -0.2174f, -0.2174f, -0.2174f};
    static final float[] RIGHT_A = {569.4f, 637.3f, 606.3f, 606.3f, 637.3f, 565.0f};
    static final float[] RIGHT_B = {-0.2175f, -0.2152f, -0.2174f, -0.2174f, -0.2152f, 0f};
    static final float[] DOTS_A = {545.4f, 612.4f, 580.4f, 580.4f, 612.4f, 527.0f};
    static final float[] DOTS_B = {-0.2217f, -0.2217f, -0.2217f, -0.2217f, -0.2217f, 0f};
    /**
     * The real screen edges in V per display, where they cut the art: the first display starts 8 px left of the screen, the
     * screens after the first sit 46 px left of it (the page list is right aligned), so the leftmost tile of display 3 is
     * cut there, and the last display ends at V 557. Nothing may reach past them.
     */
    static final float[] CLIP_LEFT = {8f, 0f, 0f, 46f, 0f, 0f};
    static final float[] CLIP_RIGHT = {1e9f, 1e9f, 1e9f, 1e9f, 1e9f, 557f};
    /** Canvas origin in V (x of canvas pixel 0). */
    static final float[] ORIGIN = {-18f, 0f, 0f, 0f, 0f, 0f};
    /** Lean of the factory artwork (px per px), measured on the oblique alpha edges of each shape.
     * The outermost tiles have one vertical screen edge, which must not contribute to the bar angle. */
    static final float[] SHEAR = {0.2171f, 0.2165f, 0.2163f, 0.2163f, 0.2165f, 0.2161f};

    private ThemeFit() {
    }

    static int slot(int display) {
        return display >= 0 && display <= 5 ? display : 1;
    }

    /**
     * Writes {scale, shear, tx, ty} (x' = x * scale + y * shear + tx, y' = y * scale + ty) for a scene of the layout in
     * style bars/ring, shown in display slot display, in an item of width x height whose title ends at top (first free y).
     * Non-positive sizes fall back to the design tile.
     */
    static void compute(int width, int height, int top, int display, boolean bars, int layout, float[] out) {
        compute(width, height, top, display, bars, layout, true, out);
    }

    /**
     * Same, with pageDots telling whether the tile shows page dots (more than one visible page; the dots appear when a hand
     * approaches). The dot column is reserved only when the tile shows dots, in any position: a one-page tile uses that room.
     */
    static void compute(int width, int height, int top, int display, boolean bars, int layout, boolean pageDots, float[] out) {
        int slot = slot(display);
        float w = width > 0 ? width : 570f;
        float h = height > 0 ? height : DESIGN_HEIGHT;
        float t = top > 0 ? top : DESIGN_TOP;
        float topY = t + TITLE_GAP;
        float room = Math.max(120f, h - BOTTOM - topY);
        float yc = topY + room / 2f;
        float maxScale = Math.min(1f, room / (DY1 - DY0));
        // All Bars layouts use the actual slanted art edge, including the tyre block.
        float shear = bars ? SHEAR[slot] : 0f;
        float[] left = ThemeProfile.left(bars, layout), right = ThemeProfile.right(bars, layout);
        float band = (DY1 - DY0) / BANDS;
        // Largest scale in [MIN_SCALE, maxScale] with a feasible horizontal offset (feasibility only shrinks as the scale grows).
        float low = MIN_SCALE, high = maxScale;
        if (feasible(high, yc, shear, slot, w, left, right, band, pageDots, out)) {
            low = high;
        } else {
            for (int i = 0; i < 18; i++) {
                float mid = (low + high) / 2f;
                if (feasible(mid, yc, shear, slot, w, left, right, band, pageDots, out)) low = mid;
                else high = mid;
            }
        }
        feasible(low, yc, shear, slot, w, left, right, band, pageDots, out);
        float offset = (out[0] + out[1]) / 2f;
        float scale = low;
        out[0] = scale;
        out[1] = -scale * shear;
        out[2] = offset + scale * shear * YC;
        out[3] = yc - scale * YC;
    }

    /**
     * Feasible horizontal offsets for the scale (out[0] = lowest, out[1] = highest). The scene point (x, y) maps to
     * x' = s * (x + shear * (YC - y)) + tx, y' = yc + s * (y - YC) and must satisfy
     * left(y') + margin <= x' <= min(right(y') - margin, dots(y') - margin), the dots term only when they are reserved.
     */
    private static boolean feasible(float s, float yc, float shear, int slot, float w, float[] left, float[] right, float band, boolean pageDots, float[] out) {
        float lowest = -1e9f, highest = 1e9f, origin = ORIGIN[slot];
        for (int i = 0; i < BANDS; i++) {
            float l = left[i];
            if (l != l) continue;
            float r = w - right[i];
            for (int edge = 0; edge < 2; edge++) {
                float y = DY0 + (i + edge) * band;
                float yy = yc + s * (y - YC);
                float min = Math.max(LEFT_A[slot] + LEFT_B[slot] * yy, CLIP_LEFT[slot]) - origin + MARGIN_LEFT;
                float screen = Math.min(RIGHT_A[slot] + RIGHT_B[slot] * yy, CLIP_RIGHT[slot]) - origin - MARGIN_RIGHT;
                float max = pageDots ? Math.min(screen, DOTS_A[slot] + DOTS_B[slot] * yy - origin - MARGIN_DOTS) : screen;
                float lean = s * shear * (YC - y);
                lowest = Math.max(lowest, min - s * l - lean);
                highest = Math.min(highest, max - s * r - lean);
            }
        }
        out[0] = lowest;
        out[1] = highest;
        return lowest <= highest;
    }
}
