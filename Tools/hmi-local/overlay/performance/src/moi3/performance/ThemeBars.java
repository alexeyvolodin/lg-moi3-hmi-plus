package moi3.performance;

/**
 * Bars theme: every gauge is a row of stepped segments with the figure above it, big and right aligned. Builds a
 * ThemeScene for an item of width w and 500 px height (title above y = 120, content 124..480), like ThemeRing.
 */
final class ThemeBars {
    static final int SEGMENTS = 36;
    static final float L = ThemeKit.SIDE;
    /** Unit next to the big figures. */
    static final float UNIT = 30f;

    private ThemeBars() {
    }

    static void build(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        scene.reset();
        scene.roles(palette);
        switch (data.layout) {
            case ThemeData.TEMPERATURE: temperature(scene, data, palette, words, width); break;
            case ThemeData.ROWS2: case ThemeData.ROWS3: case ThemeData.MONITOR: rows(scene, data, palette, words, width); break;
            case ThemeData.TYRES: tyres(scene, data, palette, words, width); break;
            case ThemeData.GMETER: gmeter(scene, data, palette, words, width); break;
            case ThemeData.COMPASS: compass(scene, data, palette, words, width); break;
            case ThemeData.ALTITUDE: altitude(scene, data, palette, words, width); break;
            case ThemeData.CLOCK: clock(scene, data, palette, words, width); break;
            case ThemeData.VU: vu(scene, data, palette, words, width); break;
            case ThemeData.SPECTRUM: spectrum(scene, data, palette, words, width); break;
            case ThemeData.SHIFT: shift(scene, data, palette, words, width); break;
            case ThemeData.LAUNCH: launch(scene, data, palette, words, width); break;
            default: scalar(scene, data, palette, words, width);
        }
    }

    /** Size (down to min) at which the number and its unit together fit into room. */
    private static float fitNumber(String text, String unit, float size, float unitSize, float room, float min) {
        float unitWidth = unit.isEmpty() ? 0f : ThemeScene.width(unit, unitSize) + Math.max(4f, unitSize * 0.42f);
        float need = ThemeScene.width(text, size);
        return need > 0f && need + unitWidth > room ? Math.max(min, size * (room - unitWidth) / need) : size;
    }

    /** Figure size that leaves room for the unit inside the given width. */
    private static float figure(ThemeData.Cell cell, float size, float room) {
        float unit = cell.unit.isEmpty() ? 0f : ThemeScene.width(cell.unit, UNIT) + Math.max(4f, UNIT * 0.42f);
        float need = ThemeScene.width(cell.text, size);
        return need > 0f && need + unit > room ? Math.max(48f, size * (room - unit) / need) : size;
    }

    private static void scalar(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell cell = data.cell(0);
        float right = width - L, span = right - L;
        String separator = ThemeReadings.separator(cell.text);
        boolean showMax = data.showMax && Double.isFinite(cell.mark) && !cell.note.isEmpty();
        float valueRight = showMax ? L + span * 0.64f : right;
        boolean has = cell.present();
        scene.numberUnit(cell.text, cell.unit, valueRight, 246f, figure(cell, 120f, valueRight - L), UNIT, ThemeScene.RIGHT, has ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
        if (showMax) {
            scene.text(ThemeKit.up(words, "instrument.max"), right, 168f, 24f, ThemeScene.RIGHT, ThemePalette.CAPTION);
            scene.numberUnit(cell.note, cell.unit, right, 210f, 44f, 24f, ThemeScene.RIGHT, ThemePalette.TEXT, ThemePalette.CAPTION);
        }
        if (!cell.tag.isEmpty()) scene.text(cell.tag, L, 168f, 24f, ThemeScene.LEFT, cell.tagColor != 0 ? cell.tagColor : ThemePalette.CAPTION);
        float top = 280f, height = 64f;
        ThemeKit.segments(scene, cell, palette, L, top, span, height, SEGMENTS, 4f);
        int caption = ThemeKit.captionColor(has);
        for (int i = 0; i <= 30; i++) {
            // A signed axis is labelled at both ends and at its zero only.
            boolean major = cell.signed ? i % 15 == 0 : i % 6 == 0;
            float x = L + span * i / 30f;
            scene.rect(x - (major ? 1f : 0.75f), 356f, major ? 2f : 1.5f, major ? 14f : 8f, ThemePalette.FAINT);
            if (major && data.showScale && !cell.minText.isEmpty()) {
                String text = i == 0 ? (cell.reversed ? cell.maxText : cell.minText) : i == 30 ? (cell.reversed ? cell.minText : cell.maxText) : mid(cell, i / 30.0, separator);
                scene.text(text, x, 396f, 24f, i == 0 ? ThemeScene.LEFT : i == 30 ? ThemeScene.RIGHT : ThemeScene.CENTER, caption);
            }
        }
    }

    private static String mid(ThemeData.Cell cell, double fraction, String separator) {
        double f = cell.reversed ? 1 - fraction : fraction;
        return ThemeKit.scaleLabel(cell.min + (cell.max - cell.min) * f, separator);
    }

    private static void temperature(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell cell = data.cell(0);
        float right = width - L, span = right - L;
        boolean has = cell.present();
        scene.numberUnit(cell.text, cell.unit, right, 246f, figure(cell, 120f, span), UNIT, ThemeScene.RIGHT, has ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
        if (!cell.tag.isEmpty()) scene.text(cell.tag, L, 180f, 28f, ThemeScene.LEFT, cell.tagColor != 0 ? cell.tagColor : ThemePalette.CAPTION);
        float top = 280f, height = 64f;
        ThemeKit.segments(scene, cell, palette, L, top, span, height, SEGMENTS, 4f);
        // Ideal range: a 6 px band under the bar in the in-range green, the same colour whatever the state of the reading.
        if (Double.isFinite(cell.idealLow)) {
            float a = L + span * ThemeKit.fraction(cell.idealLow, cell.min, cell.max), b = L + span * ThemeKit.fraction(cell.idealHigh, cell.min, cell.max);
            scene.rect(a, 352f, b - a, 6f, ThemePalette.OK);
        }
        if (data.showScale && !cell.minText.isEmpty()) {
            scene.text(cell.minText, L, 410f, 24f, ThemeScene.LEFT, ThemeKit.captionColor(has));
            scene.text(cell.maxText, right, 410f, 24f, ThemeScene.RIGHT, ThemeKit.captionColor(has));
        }
    }

    /** Several gauges as rows: caption left, figure right, bar below, optional note line. */
    private static void rows(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        int n = data.cellCount;
        float right = width - L, span = right - L;
        float footer = data.footer.isEmpty() ? 0f : 30f;
        float pitch = (ThemeKit.BOTTOM - ThemeKit.TOP - footer) / n;
        float size = n == 2 ? 64f : n == 3 ? 48f : 36f;
        float caption = n == 2 ? 24f : 22f;
        boolean note = n <= 3;
        int segments = n == 4 ? 24 : 30;
        for (int i = 0; i < n; i++) {
            ThemeData.Cell cell = data.cell(i);
            float top = ThemeKit.TOP + i * pitch;
            float baseline = top + size * 0.86f;
            float valueWidth = ThemeScene.width(cell.text, size) + (cell.unit.isEmpty() ? 0f : ThemeScene.width(cell.unit, size * 0.4f) + 8f);
            scene.text(cell.label, L, baseline, ThemeKit.fitSize(cell.label, caption, span - valueWidth - 16f), ThemeScene.LEFT, ThemePalette.CAPTION);
            scene.numberUnit(cell.text, cell.unit, right, baseline, size, Math.max(22f, size * 0.4f), ThemeScene.RIGHT, ThemeKit.figureColor(cell), ThemePalette.CAPTION);
            float barTop = top + size + 12f;
            float barHeight = Math.max(12f, Math.min(34f, pitch - size - 26f - (note ? 26f : 0f)));
            ThemeKit.segments(scene, cell, palette, L, barTop, span, barHeight, segments, n == 4 ? 3f : 4f);
            String line = !cell.tag.isEmpty() ? cell.tag : cell.note;
            if (note && !line.isEmpty()) scene.text(line, L, barTop + barHeight + 28f, 22f, ThemeScene.LEFT, cell.tagColor != 0 ? cell.tagColor : ThemePalette.CAPTION);
        }
        if (!data.footer.isEmpty()) scene.text(data.footer, right, ThemeKit.BOTTOM - 4f, 22f, ThemeScene.RIGHT, data.footerColor != 0 ? data.footerColor : ThemePalette.CAPTION);
    }

    /** Four wheels as a 2 x 2 block keeping the car's layout: front row above rear row, left wheel left. */
    private static void tyres(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float usable = width - 2 * L, gap = 28f, cell = (usable - gap) / 2f;
        float[] tops = {ThemeKit.TOP + 8f, ThemeKit.TOP + 8f + 176f};
        for (int i = 0; i < 4; i++) {
            ThemeData.Cell c = data.cell(i);
            // Both rows share the same design columns; ThemeFit aligns them with the tile's slant.
            float x = L + (i % 2) * (cell + gap), top = tops[i / 2];
            scene.text(c.label, x, top + 22f, ThemeKit.fitSize(c.label, 24f, cell), ThemeScene.LEFT, ThemePalette.CAPTION);
            float size = 56f, baseline = top + 22f + size;
            float noteWidth = c.note.isEmpty() ? 0f : ThemeScene.width(c.note, 24f) + 10f, unitWidth = c.unit.isEmpty() ? 0f : ThemeScene.width(c.unit, 24f) + 8f;
            // Figure, target suffix and unit form one line: "2.1 / 2.4 bar".
            float figure = ThemeKit.fitSize(c.text, size, cell - noteWidth - unitWidth);
            float figureWidth = ThemeScene.width(c.text, figure);
            scene.text(c.text, x, baseline, figure, ThemeScene.LEFT, ThemeKit.figureColor(c));
            if (!c.note.isEmpty()) scene.text(c.note, x + figureWidth + 10f, baseline, 24f, ThemeScene.LEFT, ThemePalette.CAPTION);
            if (!c.unit.isEmpty()) scene.text(c.unit, x + figureWidth + noteWidth + 8f, baseline, 24f, ThemeScene.LEFT, ThemePalette.CAPTION);
            ThemeKit.segments(scene, c, palette, x, baseline + 14f, cell, 16f, 14, 3f);
        }
        if (!data.footer.isEmpty()) scene.text(data.footer, width / 2f, ThemeKit.BOTTOM - 4f, 24f, ThemeScene.CENTER, ThemePalette.CAPTION);
    }

    private static void gmeter(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float right = width - L, span = right - L, mid = L + span / 2f;
        ThemeData.Cell total = data.cell(0);
        boolean has = Double.isFinite(data.lateral) && Double.isFinite(data.longitudinal);
        // The total is what matters at a glance; lateral and longitudinal are thin bars without numbers.
        scene.numberUnit(total.text, total.unit, right, 250f, 120f, UNIT, ThemeScene.RIGHT, has ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
        float height = 16f;
        bar(scene, palette, ThemeKit.up(words, "instrument.lateral"), data.lateral, 316f, height, L, span, mid, true, data);
        bar(scene, palette, ThemeKit.up(words, "instrument.longitudinalShort"), data.longitudinal, 392f, height, L, span, mid, false, data);
    }

    /** One thin g bar from the centre, to the side of the value; peaks as ticks for the lateral one. */
    private static void bar(ThemeScene scene, ThemePalette palette, String caption, double value, float top, float height, float left, float span, float mid, boolean peaks, ThemeData data) {
        boolean has = Double.isFinite(value);
        scene.text(caption, left, top - 12f, 24f, ThemeScene.LEFT, ThemeKit.captionColor(has));
        scene.rect(left, top, span, height, ThemePalette.TRACK);
        if (has) {
            float d = (float) Math.max(-1.2, Math.min(1.2, value)) / 1.2f * span / 2f;
            scene.rect(Math.min(mid, mid + d), top, Math.abs(d), height, !peaks && d < 0f ? ThemePalette.WARN : palette.accent);
        }
        if (has && peaks && data.showMax) {
            float l = (float) Math.min(1.2, data.peakLeft) / 1.2f * span / 2f, r = (float) Math.min(1.2, data.peakRight) / 1.2f * span / 2f;
            if (l > 0.5f) scene.rect(mid - l - 1.5f, top - 6f, 3f, height + 12f, palette.light);
            if (r > 0.5f) scene.rect(mid + r - 1.5f, top - 6f, 3f, height + 12f, palette.light);
        }
        scene.rect(mid - 1f, top - 8f, 2f, height + 16f, ThemePalette.DIM);
    }

    private static void compass(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float right = width - L, span = right - L, centre = width / 2f;
        boolean has = Double.isFinite(data.heading);
        double heading = has ? ((data.heading % 360) + 360) % 360 : 0;
        scene.numberUnit(data.headingText, has ? "\u00b0" : "", right, 250f, 120f, 40f, ThemeScene.RIGHT, has ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
        if (has) ThemeKit.tag(scene, data.headingWord, L, 200f, 30f, palette.light, ThemeScene.LEFT);
        // A tape of 90 degrees around the heading with the cardinal marks passing under a fixed pointer.
        float top = 290f, height = 64f, perDegree = span / 90f;
        scene.rect(L, top, span, height, ThemePalette.TRACK);
        if (has) {
            for (int d = (int) Math.floor((heading - 45) / 5) * 5; d <= heading + 45; d += 5) {
                float x = centre + (float) (d - heading) * perDegree;
                if (x < L + 2 || x > right - 2) continue;
                int wrapped = ((d % 360) + 360) % 360;
                boolean cardinal = wrapped % 45 == 0;
                scene.rect(x - 1f, top + (cardinal ? 8f : wrapped % 15 == 0 ? 20f : 34f), 2f, height - (cardinal ? 16f : wrapped % 15 == 0 ? 28f : 42f), cardinal ? ThemePalette.TEXT : ThemePalette.FAINT);
                if (cardinal && wrapped % 90 == 0) scene.text(cardinalLetter(wrapped), x, top + height + 36f, 26f, ThemeScene.CENTER, wrapped == 0 ? palette.light : ThemePalette.CAPTION);
            }
        }
        // The pointer belongs to a heading: none without data.
        if (has) {
            scene.triangle(centre - 9f, top - 14f, centre + 9f, top - 14f, centre, top - 1f, palette.accent);
            scene.rect(centre - 2f, top, 4f, height, palette.accent);
        }
    }

    static String cardinalLetter(int degrees) {
        return degrees == 0 ? "N" : degrees == 90 ? "E" : degrees == 180 ? "S" : "W";
    }

    private static void altitude(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell cell = data.cell(0);
        float right = width - L;
        // Altitude has no scale, so there is only the figure and its unit (the same as in Ring).
        scene.numberUnit(cell.text, cell.unit, right, 300f, figure(cell, 132f, right - L), 34f, ThemeScene.RIGHT, cell.present() ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
    }

    private static void clock(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float right = width - L, span = right - L;
        boolean has = data.clockSecond >= 0;
        scene.text(data.clockText, right, 270f, ThemeKit.fitSize(data.clockText, 140f, span), ThemeScene.RIGHT, has ? ThemePalette.TEXT : ThemePalette.CAPTION);
        if (has) {
            int seconds = data.clockSecond % 60;
            float segment = (span - 59 * 2f) / 60f;
            for (int i = 0; i < 60; i++) scene.rect(L + i * (segment + 2f), 310f, segment, i % 5 == 0 ? 36f : 28f, i <= seconds ? palette.accent : ThemePalette.TRACK);
            scene.text(data.clockSeconds, right, 410f, 30f, ThemeScene.RIGHT, ThemePalette.CAPTION);
        }
    }

    private static void vu(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float right = width - L, span = right - L;
        if (!data.available) {
            noSignal(scene, data, width / 2f);
            return;
        }
        for (int i = 0; i < 2; i++) {
            ThemeData.Cell cell = data.cell(i);
            float top = 150f + i * 150f;
            scene.text(cell.label, L, top + 28f, 32f, ThemeScene.LEFT, ThemePalette.TEXT);
            ThemeKit.segments(scene, cell, palette, L, top + 44f, span, 60f, 30, 4f);
            if (cell.present() && cell.value > cell.max - 4) {
                float from = L + span * ThemeKit.fraction(cell.max - 4, cell.min, cell.max), to = L + span * ThemeKit.position(cell, cell.value);
                scene.rect(from, top + 44f, Math.max(0f, to - from), 60f, ThemePalette.HOT);
            }
        }
    }

    /** The audio pages without a signal: no frame, only the words on the plain tile. */
    private static void noSignal(ThemeScene scene, ThemeData data, float cx) {
        scene.text(data.footer, cx, 312f, 36f, ThemeScene.CENTER, ThemePalette.TEXT);
    }

    private static void spectrum(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        if (!data.bandsValid) {
            noSignal(scene, data, width / 2f);
            return;
        }
        int n = ThemeData.BANDS_COUNT, steps = 14;
        float span = width - 2 * L, pitch = span / n, bottom = 430f, stepHeight = (bottom - 140f) / steps;
        for (int i = 0; i < n; i++) {
            double level = Math.max(0.0, Math.min(1.0, data.bands[i]));
            int lit = (int) Math.ceil(level * steps - 1e-9);
            for (int s = 0; s < steps; s++) {
                float y = bottom - (s + 1) * stepHeight + 3f;
                scene.rect(L + i * pitch + 2f, y, pitch - 4f, stepHeight - 3f, s < lit ? (s >= steps - 2 ? palette.light : palette.accent) : ThemePalette.TRACK);
            }
        }
        // Frequency axis as in the standard page.
        scene.text("60", L, 466f, 24f, ThemeScene.LEFT, ThemePalette.CAPTION);
        scene.text("1k", width / 2f, 466f, 24f, ThemeScene.CENTER, ThemePalette.CAPTION);
        scene.text("16k", width - L, 466f, 24f, ThemeScene.RIGHT, ThemePalette.CAPTION);
    }

    /** Labels of the rev axis (thousand rpm); constants, so a refresh formats no numbers. */
    private static final String[] RPM_TICKS = {"0", "1", "2", "3", "4", "5", "6", "7", "8"};

    private static void shift(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell cell = data.cell(0);
        float right = width - L, span = right - L;
        int warn = data.stage == 2 ? ThemePalette.HOT : data.stage == 1 ? ThemePalette.WARN : 0;
        // The speed is the figure; the rpm sits next to it on the same line, in the stage colour.
        // The speed gives way to the rpm block: its figure shrinks until at least 16 px stay free between the two.
        float rpmBlock = ThemeScene.width(cell.text, 34f) + (cell.unit.isEmpty() ? 0f : ThemeScene.width(cell.unit, 22f) + Math.max(4f, 22f * 0.42f));
        float speedSize = fitNumber(data.speedText, data.speedUnit, 132f, 32f, span - rpmBlock - 16f, 48f);
        scene.numberUnit(data.speedText, data.speedUnit, right, 424f, speedSize, 32f, ThemeScene.RIGHT, ThemePalette.TEXT, ThemePalette.CAPTION);
        cell.color = warn;
        scene.text(data.cue, right, 144f, 30f, ThemeScene.RIGHT, ThemePalette.HOT);
        ThemeKit.segments(scene, cell, palette, L, 160f, span, 56f, 32, 4f);
        float red = L + span * (float) data.redline;
        scene.rect(red, 150f, span + L - red, 4f, ThemePalette.HOT);
        for (int i = 0; i <= 8; i++) scene.text(RPM_TICKS[i], L + span * i / 8f, 246f, 22f, i == 0 ? ThemeScene.LEFT : i == 8 ? ThemeScene.RIGHT : ThemeScene.CENTER, i * 1000 >= data.redline * 8000 ? ThemePalette.HOT : ThemePalette.CAPTION);
        scene.numberUnit(cell.text, cell.unit, L, 424f, 34f, 22f, ThemeScene.LEFT, warn != 0 ? warn : ThemePalette.CAPTION, ThemePalette.CAPTION);
    }

    /**
     * Launch timer: the run time big and right aligned, the status under it, one bar that fills from the segment's start
     * speed to its end speed with both speeds under its ends, and the session best on a row of its own below a divider.
     */
    private static void launch(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell run = data.cell(0), best = data.cell(1);
        float right = width - L, span = right - L;
        boolean has = run.present();
        scene.numberUnit(run.text, run.unit, right, 236f, figure(run, 112f, span), UNIT, ThemeScene.RIGHT, run.text.equals("--") ? ThemePalette.CAPTION : ThemePalette.TEXT, ThemePalette.CAPTION);
        if (!run.tag.isEmpty()) scene.text(run.tag, L, 286f, ThemeKit.fitSize(run.tag, 28f, span), ThemeScene.LEFT, run.tagColor != 0 ? run.tagColor : ThemePalette.CAPTION);
        ThemeKit.segments(scene, run, palette, L, 304f, span, 52f, SEGMENTS, 4f);
        scene.text(run.minText, L, 396f, 24f, ThemeScene.LEFT, ThemePalette.CAPTION);
        scene.text(run.maxText, right, 396f, 24f, ThemeScene.RIGHT, ThemePalette.CAPTION);
        scene.rect(L, 414f, span, 2f, ThemePalette.TRACK);
        float label = ThemeKit.fitSize(best.label, 24f, span - 160f);
        scene.text(best.label, L, 462f, label, ThemeScene.LEFT, ThemePalette.CAPTION);
        scene.numberUnit(best.text, best.unit, right, 462f, 40f, 24f, ThemeScene.RIGHT, best.text.equals("--") ? ThemePalette.CAPTION : ThemePalette.TEXT, ThemePalette.CAPTION);
    }
}
