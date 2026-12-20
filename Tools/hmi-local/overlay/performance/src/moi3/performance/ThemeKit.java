package moi3.performance;

import java.util.Locale;

/** Small drawing helpers shared by the Ring and Bars layouts. All coordinates are in the w x 500 design tile. */
final class ThemeKit {
    /** Side margin of the design tile and the first and last content rows. */
    static final float SIDE = 40f, TOP = 124f, BOTTOM = 480f, CENTER_Y = 302f;
    static final float RING_START = -135f, RING_SPAN = 270f;
    static final double EFFICIENT_END = 7, MODERATE_END = 12, WARNING_END = 20;

    private ThemeKit() {
    }

    static float ringAngle(float fraction) {
        return RING_START + RING_SPAN * fraction;
    }

    private static final java.util.HashMap<String, String[]> UPPER = new java.util.HashMap<String, String[]>();

    /** The word in upper case; the upper-cased copy is kept until the catalogue text (the language) changes. */
    static String up(ThemeData.Words words, String key) {
        String raw = words.text(key);
        synchronized (UPPER) {
            String[] entry = UPPER.get(key);
            if (entry != null && entry[0].equals(raw)) return entry[1];
            String upper = raw.toUpperCase(Locale.ROOT);
            if (UPPER.size() < 256) UPPER.put(key, new String[] {raw, upper});
            return upper;
        }
    }

    static float fraction(double value, double low, double high) {
        if (!Double.isFinite(value) || !(high > low)) return 0f;
        return (float) Math.max(0.0, Math.min(1.0, (value - low) / (high - low)));
    }

    /** Position (0..1) of a value on the cell's axis; mirrored for steering-type pages. */
    static float position(ThemeData.Cell cell, double value) {
        float f = fraction(value, cell.min, cell.max);
        return cell.reversed ? 1f - f : f;
    }

    /** Fill colour of a bar segment at fraction f of the scale. */
    static int ramp(float f, ThemePalette palette) {
        return f < 0.35f ? palette.mid : f < 0.75f ? palette.accent : palette.light;
    }

    /** Colour of a figure: the state colour when the gauge is in a warning or critical state, else the normal text colour. */
    static int figureColor(ThemeData.Cell cell) {
        if (!cell.present()) return ThemePalette.CAPTION;
        return cell.color == ThemePalette.HOT || cell.color == ThemePalette.WARN ? cell.color : ThemePalette.TEXT;
    }

    /**
     * Pages with a state (tyres, temperatures, levels, monitor) show "normal" in the in-range green and never in the accent
     * colour: the accent is the pointer colour and may well be red or orange, which would read as a warning. Amber stays
     * the warning and red the alarm. A cell that already has a state colour is left alone.
     */
    static void normal(ThemeData.Cell cell) {
        cell.state = true;
        if (cell.color == 0 && cell.present()) cell.color = ThemePalette.OK;
    }

    /** Colour of an axis or caption text: dimmer still when the gauge has no data. */
    static int captionColor(boolean has) {
        return has ? ThemePalette.CAPTION : ThemePalette.CAPTION_NO_DATA;
    }

    static int fill(ThemeData.Cell cell, ThemePalette palette, float f) {
        if (cell.consumptionBands) {
            double value = cell.min + (cell.max - cell.min) * f;
            if (value < EFFICIENT_END) return ThemePalette.FIXED_OK;
            if (value < MODERATE_END) return palette.consumptionAccent;
            return value <= WARNING_END ? ThemePalette.WARN : ThemePalette.HOT;
        }
        return cell.color != 0 ? cell.color : ramp(f, palette);
    }

    /** Font size at which the text is at most maxWidth wide (never above size, never below 16). */
    static float fitSize(String text, float size, float maxWidth) {
        float width = ThemeScene.width(text, size);
        return width > maxWidth ? Math.max(16f, size * maxWidth / width) : size;
    }

    /** Status tag: a dark plate of the state colour with a 3 px bar on its left edge; returns the tag width. */
    static float tag(ThemeScene scene, String text, float x, float baseline, float size, int color, int align) {
        float width = ThemeScene.width(text, size) + 2 * 9f + 3f;
        float left = align == ThemeScene.CENTER ? x - width / 2f : align == ThemeScene.RIGHT ? x - width : x;
        float top = baseline - ThemeScene.ASCENT * size - 4f;
        float height = (ThemeScene.ASCENT + ThemeScene.DESCENT) * size + 8f;
        scene.rect(left, top, width, height, ThemePalette.tint(scene.shown(color), 0.2f));
        scene.rect(left, top, 3f, height, color);
        scene.text(text, left + 3f + 9f, baseline, size, ThemeScene.LEFT, color);
        return width;
    }

    static String scaleLabel(double value, String separator) {
        double rounded = Math.rint(value);
        if (Math.abs(value - rounded) >= 1e-6) return ThemeData.fixed(value, 1, separator);
        return whole((long) rounded);
    }

    /**
     * Scale number of a dial on its face: whole numbers and one decimal as the standard scale numbers (PerformanceValues.scaleLabel),
     * two decimals below 10 so the quarter steps of a 0..3 axis read 0.75 and 2.25 as on the standard boost dial.
     */
    static String faceScale(double value) {
        if (Math.abs(value) >= 10 || Math.abs(value - Math.rint(value)) < 1e-6) return PerformanceValues.scaleLabel(value);
        return java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** Axis end with its sign ("+800"); the text of a whole axis end is kept, so a steady axis builds nothing per refresh. */
    static String signedScaleLabel(double value) {
        long rounded = Math.round(value);
        if (rounded >= 0 && rounded < WHOLE.length && Math.abs(value - rounded) < 1e-6) return PLUS[(int) rounded];
        return "+" + scaleLabel(value, ".");
    }

    private static final String[] WHOLE = new String[1024], PLUS = new String[1024];

    static {
        for (int i = 0; i < WHOLE.length; i++) {
            WHOLE[i] = Integer.toString(i);
            PLUS[i] = "+" + i;
        }
    }

    /** A whole number as text; the small ones (every gauge figure, percentage and axis end) are shared constants. */
    static String whole(long value) {
        return value >= 0 && value < WHOLE.length ? WHOLE[(int) value] : Long.toString(value);
    }

    /** Segmented bar along x..x+width at y with the given height; fills segments up to (or around zero for) the position. */
    static void segments(ThemeScene scene, ThemeData.Cell cell, ThemePalette palette, float x, float y, float width, float height, int count, float gap) {
        float segment = (width - gap * (count - 1)) / count;
        boolean has = cell.present();
        float at = has ? position(cell, cell.value) : -1f;
        float zero = cell.signed ? position(cell, 0.0) : 0f;
        for (int i = 0; i < count; i++) {
            float f = (i + 0.5f) / count;
            boolean on = has && (cell.signed ? f >= Math.min(zero, at) && f <= Math.max(zero, at) : f <= at);
            int color = !on ? ThemePalette.TRACK : cell.signed ? (cell.color != 0 ? cell.color : palette.accent) : fill(cell, palette, f);
            scene.rect(x + i * (segment + gap), y, segment, height, color);
        }
        if (cell.signed) scene.rect(x + width * zero - 1.5f, y - 6f, 3f, height + 12f, ThemePalette.DIM);
        // No data, no marks: the target and peak marks belong to a reading.
        if (has && Double.isFinite(cell.mark)) {
            float mx = x + width * position(cell, cell.mark);
            scene.triangle(mx - 6f, y + height + 14f, mx + 6f, y + height + 14f, mx, y + height + 2f, cell.state ? ThemePalette.TEXT : palette.light);
        }
        if (has && Double.isFinite(cell.peak)) scene.rect(x + width * position(cell, cell.peak) - 2f, y - 6f, 4f, height + 12f, ThemePalette.TEXT);
    }

    /** Full ring track plus fill for one gauge centred on cx, cy with mid radius r and stroke w. */
    static void ring(ThemeScene scene, ThemeData.Cell cell, ThemePalette palette, float cx, float cy, float r, float w, boolean tiers) {
        float inner = r - w / 2f, outer = r + w / 2f;
        scene.arc(cx, cy, inner, outer, RING_START, RING_START + RING_SPAN, ThemePalette.TRACK);
        if (!cell.present()) return;
        float at = position(cell, cell.value);
        if (cell.signed) {
            float zero = position(cell, 0.0);
            scene.arc(cx, cy, inner, outer, ringAngle(Math.min(at, zero)), ringAngle(Math.max(at, zero)), cell.color != 0 ? cell.color : palette.accent);
            scene.radial(cx, cy, ringAngle(zero), inner - 5f, outer + 5f, 2f, ThemePalette.DIM);
        } else if (cell.consumptionBands) {
            float efficient = position(cell, EFFICIENT_END), moderate = position(cell, MODERATE_END), warning = position(cell, WARNING_END);
            scene.arc(cx, cy, inner, outer, RING_START, ringAngle(Math.min(at, efficient)), ThemePalette.FIXED_OK);
            scene.arc(cx, cy, inner, outer, ringAngle(efficient), ringAngle(Math.min(at, moderate)), palette.consumptionAccent);
            scene.arc(cx, cy, inner, outer, ringAngle(moderate), ringAngle(Math.min(at, warning)), ThemePalette.WARN);
            scene.arc(cx, cy, inner, outer, ringAngle(warning), ringAngle(at), ThemePalette.HOT);
        } else if (cell.color != 0) {
            scene.arc(cx, cy, inner, outer, RING_START, ringAngle(at), cell.color);
        } else if (tiers) {
            scene.arc(cx, cy, inner, outer, RING_START, ringAngle(Math.min(at, 0.66f)), palette.accent);
            if (at > 0.66f) scene.arc(cx, cy, inner, outer, ringAngle(0.66f), ringAngle(Math.min(at, 0.83f)), palette.light);
            if (at > 0.83f) scene.arc(cx, cy, inner, outer, ringAngle(0.83f), ringAngle(at), ThemePalette.TEXT);
        } else {
            scene.arc(cx, cy, inner, outer, RING_START, ringAngle(at), palette.accent);
        }
        if (Double.isFinite(cell.peak)) scene.radial(cx, cy, ringAngle(position(cell, cell.peak)), inner - 7f, outer + 7f, 4f, ThemePalette.TEXT);
        if (Double.isFinite(cell.mark)) {
            double a = Math.toRadians(ringAngle(position(cell, cell.mark)));
            float s = (float) Math.sin(a), c = (float) -Math.cos(a);
            float r0 = inner - 4f, r1 = inner - 4f - Math.max(8f, w * 0.5f), half = Math.max(5f, w * 0.22f);
            scene.triangle(cx + r0 * s, cy + r0 * c, cx + r1 * s - half * c, cy + r1 * c + half * s, cx + r1 * s + half * c, cy + r1 * c - half * s, cell.state ? ThemePalette.TEXT : palette.light);
        }
    }
}
