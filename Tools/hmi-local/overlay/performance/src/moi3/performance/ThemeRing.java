package moi3.performance;

/**
 * Ring theme: every gauge is a 270 degree ring opening downwards, with the figure inside it. One big ring for a
 * single reading, mini rings for several. Builds a ThemeScene for an item of width w and 500 px height; the factory
 * title owns y < 120 and the content runs from 124 to about 480.
 */
final class ThemeRing {
    static final float CY = 300f, RADIUS = 132f, WIDTH = 34f;

    private ThemeRing() {
    }

    static void build(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        scene.reset();
        scene.roles(palette);
        switch (data.layout) {
            case ThemeData.TEMPERATURE: temperature(scene, data, palette, words, width); break;
            case ThemeData.ROWS2: case ThemeData.ROWS3:
                rows(scene, data, palette, words, width); break;
            case ThemeData.MONITOR: monitor(scene, data, palette, words, width); break;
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

    // ---- Ring on a dial face ---------------------------------------------------------------------------------------

    /** The face the ring sits on is drawn at a reference size of 362 px; the ring is 125.5 px (outer edge) by 20 px there, inside the printed ticks, and everything scales with size / 362. */
    static final float FACE_REF = 362f, FACE_OUTER = 125.5f, FACE_WIDTH = 20f;
    /**
     * Colours the face ring needs, as opaque equivalents over the face's #222222 (the alpha of a mesh or a text area is not trusted
     * in the car): track 0xA63C3C3C -> 0x333333, unit 0xB3FFFFFF -> 0xBDBDBD and the MAX line 0x99FFFFFF -> 0xA7A7A7, lifted to 0xB0B0B0 to read at 7:1.
     */
    static final int FACE_TRACK = 0xFF333333, FACE_UNIT = 0xFFBDBDBD, FACE_MAX = 0xFFB0B0B0;
    /** Smallest visible sweep (degrees) of a reading above the minimum, and the width of the brighter cap at the end of the fill. */
    static final float FACE_MIN_SWEEP = 12f, FACE_CAP = 3.2f;

    /** The colour moved towards white by amount (opaque). */
    private static int lighter(int argb, float amount) {
        int r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        r += Math.round((255 - r) * amount);
        g += Math.round((255 - g) * amount);
        b += Math.round((255 - b) * amount);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /**
     * Ring on a dial face (Ring theme with a face chosen in the settings): the single reading of a scalar or temperature dial
     * as a ring inside the printed ticks of the face, centred on cx, cy and sized from the face's diameter. The face itself
     * (art, ticks, scale numbers) is the standard dial and is not part of the scene.
     */
    static void buildFace(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, float cx, float cy, float size) {
        scene.reset();
        scene.roles(palette);
        float k = size / FACE_REF, outer = FACE_OUTER * k, w = FACE_WIDTH * k, rad = outer - w / 2f, inner = rad - w / 2f;
        ThemeData.Cell cell = data.cell(0);
        boolean has = cell.present();
        faceRing(scene, cell, palette, cx, cy, rad, w, k, data.layout != ThemeData.TEMPERATURE, data.showMax);
        if (!has) {
            scene.text(cell.text.isEmpty() ? "--" : cell.text, cx, cy + 20f * k, faceFigure(cell.text, "", 0f, 85f * k, inner, k), ThemeScene.CENTER, ThemePalette.CAPTION);
            return;
        }
        if (data.layout == ThemeData.TEMPERATURE) {
            // Ideal range: a band hugging the inside of the ring (the outside belongs to the peak marker and the ticks).
            if (Double.isFinite(cell.idealLow))
                scene.arc(cx, cy, inner - 9f * k, inner - 4f * k, ThemeKit.ringAngle(ThemeKit.fraction(cell.idealLow, cell.min, cell.max)),
                    ThemeKit.ringAngle(ThemeKit.fraction(cell.idealHigh, cell.min, cell.max)), ThemePalette.OK);
            scene.radial(cx, cy, ThemeKit.ringAngle(ThemeKit.position(cell, cell.value)), inner - 13f * k, outer + 3f * k, 5f * k, ThemePalette.TEXT);
            float unit = 26f * k;
            scene.numberUnit(cell.text, cell.unit, cx, cy + 20f * k, faceFigure(cell.text, cell.unit, unit, 85f * k, inner, k), unit, ThemeScene.CENTER, ThemePalette.TEXT, FACE_UNIT);
            if (!cell.tag.isEmpty()) scene.text(cell.tag, cx, cy + 66f * k, faceFit(cell.tag, 24f * k, 150f * k, k), ThemeScene.CENTER, cell.tagColor != 0 ? cell.tagColor : FACE_MAX);
            return;
        }
        // A long unit (L/100 km, kWh/100 km) gets a line of its own under the figure.
        boolean stacked = cell.unit.length() > 4;
        if (stacked) {
            scene.text(cell.text, cx, cy + 14f * k, faceFit(cell.text, 92f * k, 2 * inner - 28f * k, k), ThemeScene.CENTER, ThemePalette.TEXT);
            scene.text(cell.unit, cx, cy + 50f * k, faceFit(cell.unit, 26f * k, 150f * k, k), ThemeScene.CENTER, FACE_UNIT);
        } else {
            float unit = 28f * k;
            scene.numberUnit(cell.text, cell.unit, cx, cy + 20f * k, faceFigure(cell.text, cell.unit, unit, 85f * k, inner, k), unit, ThemeScene.CENTER, ThemePalette.TEXT, FACE_UNIT);
        }
        float line = stacked ? cy + 88f * k : cy + 64f * k;
        if (data.showMax && Double.isFinite(cell.mark) && !cell.note.isEmpty()) {
            String max = ThemeKit.up(words, "instrument.max") + " " + cell.note + (cell.unit.isEmpty() || stacked ? "" : " " + cell.unit);
            scene.text(max, cx, line, faceFit(max, 22f * k, 150f * k, k), ThemeScene.CENTER, FACE_MAX);
        } else if (!cell.tag.isEmpty()) {
            scene.text(cell.tag, cx, line, faceFit(cell.tag, 24f * k, 150f * k, k), ThemeScene.CENTER, cell.tagColor != 0 ? cell.tagColor : FACE_MAX);
        }
    }

    /** Ring instruments use their own scales inside the optional standard dial artwork. */
    static void buildInstrumentFace(ThemeScene scene, ThemeData data, ThemePalette palette, DialFace face, float cx, float cy, float size) {
        scene.reset();
        scene.roles(palette);
        float k = size / FACE_REF;
        if (face.vectorFill()) {
            float radius = 155f * k;
            scene.arc(cx, cy, 0f, radius, 0f, 360f, face.fillColor);
            scene.arc(cx, cy, radius - 1.5f * k, radius + 1.5f * k, 0f, 360f, ThemePalette.FAINT);
        }
        switch (data.layout) {
            case ThemeData.GMETER:
                // Inset artwork already supplies the outside circle of the centred G-meter grid.
                boolean has = gmeterPlot(scene, data, palette, cx, cy, 88f * k, 0.75f * k, 0xFF686872, !face.insetRim);
                // The reading occupies the lower band of the dial, clear of the grid and the inset rim.
                scene.numberUnit(data.cell(0).text, data.cell(0).unit, cx, cy + 144f * k,
                    faceFigure(data.cell(0).text, data.cell(0).unit, 22f * k, 42f * k, 90f * k, k),
                    22f * k, ThemeScene.CENTER, has ? ThemePalette.TEXT : FACE_UNIT, FACE_UNIT);
                break;
            case ThemeData.CLOCK:
                faceClock(scene, data, palette, cx, cy, k);
                break;
            case ThemeData.SHIFT:
                faceShift(scene, data, palette, cx, cy, k);
                break;
            default:
                throw new IllegalArgumentException("Unsupported Ring instrument face layout " + data.layout);
        }
    }

    private static void faceClock(ThemeScene scene, ThemeData data, ThemePalette palette, float cx, float cy, float k) {
        boolean has = data.clockSecond >= 0;
        float inner = 110f * k, outer = 121f * k;
        scene.arc(cx, cy, inner, outer, 0f, 360f, FACE_TRACK);
        for (int i = 0; i < 60; i++) {
            boolean hour = i % 5 == 0;
            scene.radial(cx, cy, i * 6f, 130f * k, (hour ? 146f : 138f) * k,
                (hour ? 3f : 2f) * k, hour ? ThemePalette.TEXT : ThemePalette.FAINT);
        }
        if (has) scene.arc(cx, cy, inner, outer, 0f, Math.max(0.5f, (data.clockSecond % 60) * 6f), palette.accent);
        scene.text(data.clockText, cx, cy + 24f * k, faceFit(data.clockText, 84f * k, 190f * k, k),
            ThemeScene.CENTER, has ? ThemePalette.TEXT : FACE_UNIT);
        if (has) scene.text(data.clockSeconds, cx, cy + 67f * k, 26f * k, ThemeScene.CENTER, FACE_UNIT);
    }

    private static void faceShift(ThemeScene scene, ThemeData data, ThemePalette palette, float cx, float cy, float k) {
        ThemeData.Cell cell = data.cell(0);
        float outer = FACE_OUTER * k, w = FACE_WIDTH * k, r = outer - w / 2f, inner = outer - w;
        int warning = data.stage == 2 ? ThemePalette.HOT : data.stage == 1 ? ThemePalette.WARN : 0;
        cell.color = warning;
        ThemeKit.ring(scene, cell, palette, cx, cy, r, w, false);
        scene.arc(cx, cy, outer + 4f * k, outer + 9f * k, ThemeKit.ringAngle((float) data.redline), ThemeKit.ringAngle(1f), ThemePalette.HOT);
        for (int i = 0; i <= 8; i++) {
            scene.radial(cx, cy, ThemeKit.ringAngle(i / 8f), outer + 13f * k, outer + 21f * k, 2.5f * k, ThemePalette.FAINT);
        }
        float unit = 24f * k;
        scene.numberUnit(data.speedText, data.speedUnit, cx, cy + 20f * k,
            faceFigure(data.speedText, data.speedUnit, unit, 85f * k, inner, k), unit, ThemeScene.CENTER, ThemePalette.TEXT, FACE_UNIT);
        scene.text(data.cue, cx, cy - 54f * k, faceFit(data.cue, 30f * k, 136f * k, k), ThemeScene.CENTER, ThemePalette.HOT);
        scene.numberUnit(cell.text, cell.unit, cx, cy + 61f * k, 32f * k, 24f * k,
            ThemeScene.CENTER, warning != 0 ? warning : FACE_UNIT, FACE_UNIT);
        if (data.showScale && !cell.minText.isEmpty()) {
            scene.text(cell.minText, cx - 96f * k, cy + 116f * k, 24f * k, ThemeScene.CENTER, FACE_UNIT);
            scene.text(cell.maxText, cx + 96f * k, cy + 116f * k, 24f * k, ThemeScene.CENTER, FACE_UNIT);
        }
    }

    /** ThemeKit.fitSize with the smallest size scaled with the face (16 px on the 362 px reference face), so a smaller face keeps its text inside the ring. */
    private static float faceFit(String text, float size, float maxWidth, float k) {
        float width = ThemeScene.width(text, size);
        return width > maxWidth ? Math.max(16f * k, size * maxWidth / width) : size;
    }

    /** The figure and its unit side by side must fit inside the ring (inner = inner radius): the figure shrinks by what the unit takes. */
    private static float faceFigure(String text, String unit, float unitSize, float size, float inner, float k) {
        float room = 2 * inner - 28f * k;
        float unitWidth = unit == null || unit.isEmpty() ? 0f : ThemeScene.width(unit, unitSize) + Math.max(4f, unitSize * 0.42f);
        return faceFit(text, size, room - unitWidth, k);
    }

    /**
     * The face ring: neutral track, a brighter end cap and, with showMax, the target (peak) marker outside the ring. A scalar dial
     * (tiers) has the colour tiers and a minimum sweep, kept short of the peak mark so the fill never passes the peak; the
     * temperature pages have no minimum sweep, their needle marks the value.
     */
    private static void faceRing(ThemeScene scene, ThemeData.Cell cell, ThemePalette palette, float cx, float cy, float r, float w, float k, boolean tiers, boolean showMax) {
        float inner = r - w / 2f, outer = r + w / 2f;
        scene.arc(cx, cy, inner, outer, ThemeKit.RING_START, ThemeKit.RING_START + ThemeKit.RING_SPAN, FACE_TRACK);
        if (!cell.present()) return;
        int last;
        float at = ThemeKit.position(cell, cell.value);
        float capFrom, capTo;
        if (cell.signed) {
            // Signed axes (power, energy flow) fill from the zero mark to the reading.
            float zero = ThemeKit.position(cell, 0.0);
            int color = cell.color != 0 ? cell.color : palette.accent;
            scene.arc(cx, cy, inner, outer, ThemeKit.ringAngle(Math.min(at, zero)), ThemeKit.ringAngle(Math.max(at, zero)), color);
            scene.radial(cx, cy, ThemeKit.ringAngle(zero), inner - 3f * k, outer + 3f * k, 2f * k, ThemePalette.DIM);
            last = color;
            float end = ThemeKit.ringAngle(at);
            float zeroAngle = ThemeKit.ringAngle(zero);
            // The cap stays between the zero mark and the reading: a reading close to zero gets a shorter cap, never one across zero.
            capFrom = at < zero ? end : Math.max(zeroAngle, end - FACE_CAP);
            capTo = at < zero ? Math.min(zeroAngle, end + FACE_CAP) : end;
            if (Math.abs(at - zero) * ThemeKit.RING_SPAN < 1f) capTo = capFrom;   // at zero there is no fill to cap
        } else {
            if (tiers) {
                // A reading just above the minimum still shows a few degrees of fill, but never more than the real position
                // needs once the peak is known: the sweep stops at the peak mark (the reading never exceeds its own peak).
                float sweep = cell.value > cell.min ? FACE_MIN_SWEEP / ThemeKit.RING_SPAN : 0f;
                if (Double.isFinite(cell.mark)) sweep = Math.min(sweep, ThemeKit.position(cell, cell.mark));
                at = Math.max(at, sweep);
            }
            if (cell.consumptionBands) {
                float efficient = ThemeKit.position(cell, ThemeKit.EFFICIENT_END), moderate = ThemeKit.position(cell, ThemeKit.MODERATE_END), warning = ThemeKit.position(cell, ThemeKit.WARNING_END);
                scene.arc(cx, cy, inner, outer, ThemeKit.RING_START, ThemeKit.ringAngle(Math.min(at, efficient)), ThemePalette.FIXED_OK);
                scene.arc(cx, cy, inner, outer, ThemeKit.ringAngle(efficient), ThemeKit.ringAngle(Math.min(at, moderate)), palette.consumptionAccent);
                scene.arc(cx, cy, inner, outer, ThemeKit.ringAngle(moderate), ThemeKit.ringAngle(Math.min(at, warning)), ThemePalette.WARN);
                scene.arc(cx, cy, inner, outer, ThemeKit.ringAngle(warning), ThemeKit.ringAngle(at), ThemePalette.HOT);
                // The cap takes the colour of the last band painted with some length: on a band limit that is the band below it.
                last = at <= efficient ? ThemePalette.FIXED_OK : at <= moderate ? palette.consumptionAccent : at <= warning ? ThemePalette.WARN : ThemePalette.HOT;
            } else if (cell.color != 0) {
                scene.arc(cx, cy, inner, outer, ThemeKit.RING_START, ThemeKit.ringAngle(at), cell.color);
                last = cell.color;
            } else {
                scene.arc(cx, cy, inner, outer, ThemeKit.RING_START, ThemeKit.ringAngle(Math.min(at, 0.66f)), palette.accent);
                last = palette.accent;
                if (tiers && at > 0.66f) {
                    scene.arc(cx, cy, inner, outer, ThemeKit.ringAngle(0.66f), ThemeKit.ringAngle(Math.min(at, 0.83f)), palette.light);
                    last = palette.light;
                }
                if (tiers && at > 0.83f) {
                    scene.arc(cx, cy, inner, outer, ThemeKit.ringAngle(0.83f), ThemeKit.ringAngle(at), ThemePalette.TEXT);
                    last = ThemePalette.TEXT;
                }
            }
            float end = ThemeKit.ringAngle(at);
            capFrom = Math.max(ThemeKit.RING_START, end - FACE_CAP);
            capTo = end;
        }
        // Brighter cap on the last degrees of the fill, so even a short fill ends on a clear mark.
        scene.arc(cx, cy, inner, outer, capFrom, capTo, lighter(scene.shown(last), 0.5f));
        if (showMax && Double.isFinite(cell.mark)) {
            double a = Math.toRadians(ThemeKit.ringAngle(ThemeKit.position(cell, cell.mark)));
            float s = (float) Math.sin(a), c = (float) -Math.cos(a);
            float r0 = outer + 1.5f * k, r1 = r0 + 14.5f * k, half = 8f * k;
            scene.triangle(cx + r0 * s, cy + r0 * c, cx + r1 * s - half * c, cy + r1 * c + half * s, cx + r1 * s + half * c, cy + r1 * c - half * s,
                cell.state ? ThemePalette.TEXT : palette.light);
        }
    }

    private static void ticks(ThemeScene scene, float cx, float cy, float outer, int count, int major) {
        for (int i = 0; i <= count; i++) {
            boolean big = i % major == 0;
            scene.radial(cx, cy, ThemeKit.ringAngle((float) i / count), outer + 8f, outer + (big ? 22f : 15f), big ? 3f : 2f, ThemePalette.FAINT);
        }
    }

    private static void endLabels(ThemeScene scene, float cx, String low, String high, int color) {
        scene.text(low, cx - 100f, CY + 142f, 24f, ThemeScene.CENTER, color);
        scene.text(high, cx + 100f, CY + 142f, 24f, ThemeScene.CENTER, color);
    }

    /** Inner figure of the big ring, shrunk when the text would touch the ring. */
    /** The figure and its unit side by side must stay inside the ring: the figure shrinks by what the unit takes. */
    private static float figure(String text, String unit, float unitSize, float size) {
        return figure(text, unit, unitSize, size, RADIUS, WIDTH);
    }

    private static float figure(String text, String unit, float unitSize, float size, float r, float w) {
        float inner = 2 * (r - w / 2f) - 28f;
        float unitWidth = unit == null || unit.isEmpty() ? 0f : ThemeScene.width(unit, unitSize) + Math.max(4f, unitSize * 0.42f);
        return ThemeKit.fitSize(text, size, inner - unitWidth);
    }

    private static void scalar(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell cell = data.cell(0);
        float cx = width / 2f;
        ThemeKit.ring(scene, cell, palette, cx, CY, RADIUS, WIDTH, true);
        ticks(scene, cx, CY, RADIUS + WIDTH / 2f, 18, 3);
        boolean has = cell.present();
        // A long unit (L/100 km, kWh/100 km) would leave the figure small beside it: it gets a line of its own under the figure.
        boolean stacked = cell.unit.length() > 4;
        int figureColor = has ? ThemePalette.TEXT : ThemePalette.CAPTION;
        if (stacked) {
            scene.text(cell.text, cx, CY + 16f, ThemeKit.fitSize(cell.text, 88f, 2 * (RADIUS - WIDTH / 2f) - 28f), ThemeScene.CENTER, figureColor);
            scene.text(cell.unit, cx, CY + 54f, ThemeKit.fitSize(cell.unit, 26f, 150f), ThemeScene.CENTER, ThemePalette.CAPTION);
        } else {
            float size = figure(cell.text, cell.unit, 28f, 88f);
            scene.numberUnit(cell.text, cell.unit, cx, CY + 22f, size, 28f, ThemeScene.CENTER, figureColor, ThemePalette.CAPTION);
        }
        // The line under the figure sits in the lower part of the ring, where the ring is narrow: the unit is not repeated when it has its own line.
        float line = stacked ? CY + 88f : CY + 62f;
        if (data.showMax && Double.isFinite(cell.mark) && !cell.note.isEmpty()) {
            String max = ThemeKit.up(words, "instrument.max") + " " + cell.note + (cell.unit.isEmpty() || stacked ? "" : " " + cell.unit);
            scene.text(max, cx, line, ThemeKit.fitSize(max, stacked ? 22f : 24f, 170f), ThemeScene.CENTER, ThemePalette.CAPTION);
        }
        if (data.showScale && !cell.minText.isEmpty()) endLabels(scene, cx, cell.reversed ? cell.maxText : cell.minText, cell.reversed ? cell.minText : cell.maxText, ThemeKit.captionColor(has));
        if (cell.signed && data.showScale) scene.text("0", cx, CY - RADIUS + WIDTH / 2f + 40f, 24f, ThemeScene.CENTER, ThemeKit.captionColor(has));
        if (!cell.tag.isEmpty()) scene.text(cell.tag, cx, line, 24f, ThemeScene.CENTER, cell.tagColor != 0 ? cell.tagColor : ThemePalette.CAPTION);
    }

    private static void temperature(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell cell = data.cell(0);
        float cx = width / 2f, outer = RADIUS + WIDTH / 2f;
        ThemeKit.ring(scene, cell, palette, cx, CY, RADIUS, WIDTH, false);
        // Ideal range: a 6 px band hugging the ring in the in-range green, the same colour whatever the state of the reading.
        if (Double.isFinite(cell.idealLow))
            scene.arc(cx, CY, outer + 3f, outer + 9f, ThemeKit.ringAngle(ThemeKit.fraction(cell.idealLow, cell.min, cell.max)),
                ThemeKit.ringAngle(ThemeKit.fraction(cell.idealHigh, cell.min, cell.max)), ThemePalette.OK);
        if (cell.present()) scene.radial(cx, CY, ThemeKit.ringAngle(ThemeKit.position(cell, cell.value)), RADIUS - WIDTH / 2f - 8f, outer + 8f, 5f, ThemePalette.TEXT);
        scene.numberUnit(cell.text, cell.unit, cx, CY + 22f, figure(cell.text, cell.unit, 30f, 88f), 30f, ThemeScene.CENTER, cell.present() ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
        if (!cell.tag.isEmpty()) scene.text(cell.tag, cx, CY + 66f, 28f, ThemeScene.CENTER, cell.tagColor != 0 ? cell.tagColor : ThemePalette.CAPTION);
        if (data.showScale && !cell.minText.isEmpty()) endLabels(scene, cx, cell.minText, cell.maxText, ThemeKit.captionColor(cell.present()));
    }

    /** Several gauges as mini rings: one row of 2 or 3, or a 2 x 2 grid of 4 (tyres, monitor). */
    private static void rows(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        int n = data.cellCount;
        float usable = width - 2 * ThemeKit.SIDE;
        float r = Math.min(n == 2 ? 104f : 76f, usable / (2f * n) - 12f);
        float stroke = Math.max(10f, r * 0.24f), outer = r + stroke / 2f;
        float valueSize = Math.max(26f, r * (n == 2 ? 0.62f : 0.6f)), unitSize = Math.max(20f, valueSize * 0.42f);
        float caption = n == 2 ? 24f : 22f;
        float footer = data.footer.isEmpty() ? 0f : 28f;
        float blockTop = ThemeKit.TOP, blockBottom = ThemeKit.BOTTOM - footer;
        float cellHeight = 2 * outer + caption + 10f + 26f;
        float slack = Math.max(0f, (blockBottom - blockTop) - cellHeight);
        for (int i = 0; i < n; i++) {
            ThemeData.Cell cell = data.cell(i);
            float cx = width / 2f + (i - (n - 1) / 2f) * (usable / n);
            float cy = blockTop + slack / 2f + outer;
            ThemeKit.ring(scene, cell, palette, cx, cy, r, stroke, false);
            scene.numberUnit(cell.text, cell.unit, cx, cy + valueSize * 0.34f, ThemeKit.fitSize(cell.text, valueSize, 2 * (r - stroke / 2f) - 14f), unitSize, ThemeScene.CENTER,
                ThemeKit.figureColor(cell), ThemePalette.CAPTION);
            float cellWidth = usable / n - 8f;
            scene.text(cell.label, cx, cy + outer + caption + 4f, ThemeKit.fitSize(cell.label, caption, cellWidth), ThemeScene.CENTER, ThemePalette.CAPTION);
            String line = !cell.tag.isEmpty() ? cell.tag : cell.note;
            if (!line.isEmpty()) scene.text(line, cx, cy + outer + caption + 4f + 26f, ThemeKit.fitSize(line, 22f, cellWidth), ThemeScene.CENTER, cell.tagColor != 0 ? cell.tagColor : ThemePalette.CAPTION);
        }
        if (!data.footer.isEmpty()) scene.text(data.footer, width / 2f, ThemeKit.BOTTOM - 4f, 22f, ThemeScene.CENTER, data.footerColor != 0 ? data.footerColor : ThemePalette.CAPTION);
    }

    /**
     * HMI monitor: four rings in a 2 x 2 grid, as large as the tile allows. The grid is narrow (the columns are 176 px apart)
     * so the fit never has to shrink it, and the second row sits 20 px left of the first, which is how far the tile edges lean
     * between the rows. Reserve the bottom line for uptime so every HMI Monitor look retains all five system readings.
     */
    private static void monitor(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        final float outer = 62f, pitch = 176f, lean = 10f, caption = 24f, rowGap = 6f, captionGap = 4f;
        float r = outer / 1.12f, stroke = Math.max(10f, r * 0.24f), inner = r - stroke / 2f;
        float valueSize = r * 0.84f, unitSize = Math.max(20f, valueSize * 0.42f);
        float cellHeight = 2 * outer + captionGap + caption * (1f + ThemeScene.DESCENT);
        float footer = data.footer.isEmpty() ? 0f : 30f;
        float slack = Math.max(0f, (ThemeKit.BOTTOM - ThemeKit.TOP - footer) - (2 * cellHeight + rowGap));
        for (int i = 0; i < data.cellCount; i++) {
            ThemeData.Cell cell = data.cell(i);
            float cx = width / 2f + (i % 2 == 0 ? -pitch : pitch) / 2f + (i < 2 ? lean : -lean);
            float cy = ThemeKit.TOP + slack / 2f + outer + (i / 2) * (cellHeight + rowGap);
            ThemeKit.ring(scene, cell, palette, cx, cy, r, stroke, false);
            // The figure and its unit stay inside the ring: the line is as wide as the chord at the top of the digits.
            float chord = 2f * (float) Math.sqrt(inner * inner - 0.16f * valueSize * valueSize) - 8f;
            float unitWidth = cell.unit.isEmpty() ? 0f : ThemeScene.width(cell.unit, unitSize) + Math.max(4f, unitSize * 0.42f);
            scene.numberUnit(cell.text, cell.unit, cx, cy + valueSize * 0.34f, ThemeKit.fitSize(cell.text, valueSize, chord - unitWidth), unitSize, ThemeScene.CENTER,
                ThemeKit.figureColor(cell), ThemePalette.CAPTION);
            scene.text(cell.label, cx, cy + outer + captionGap + caption, ThemeKit.fitSize(cell.label, caption, pitch - 10f), ThemeScene.CENTER, ThemePalette.CAPTION);
        }
        if (!data.footer.isEmpty()) scene.text(data.footer, width / 2f, ThemeKit.BOTTOM - 4f, ThemeKit.fitSize(data.footer, 22f, 320f), ThemeScene.CENTER, ThemePalette.CAPTION);
    }

    /**
     * Four wheels in the car's layout (front row above rear row, left wheel left). Each quadrant has the label on top, a
     * ring on its left (pressure against the target) and, to the right of the ring, the figure with its unit and below it
     * the target. The figure is as large as in Bars.
     */
    private static void tyres(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float usable = width - 2 * ThemeKit.SIDE, gap = 16f, quadrant = (usable - gap) / 2f;
        float r = 46f, stroke = 15f, outer = r + stroke / 2f;
        float[] tops = {ThemeKit.TOP + 6f, ThemeKit.TOP + 6f + 180f};
        for (int i = 0; i < 4; i++) {
            ThemeData.Cell c = data.cell(i);
            float x0 = ThemeKit.SIDE + (i % 2) * (quadrant + gap), top = tops[i / 2];
            scene.text(c.label, x0, top + 20f, ThemeKit.fitSize(c.label, 22f, quadrant), ThemeScene.LEFT, ThemePalette.CAPTION);
            float cy = top + 34f + outer;
            ThemeKit.ring(scene, c, palette, x0 + outer, cy, r, stroke, false);
            float x = x0 + 2 * outer + 14f, room = quadrant - 2 * outer - 14f;
            float unitWidth = c.unit.isEmpty() ? 0f : ThemeScene.width(c.unit, 24f) + 10f;
            float figure = ThemeKit.fitSize(c.text, 56f, room - unitWidth);
            scene.numberUnit(c.text, c.unit, x, cy + 6f, figure, 24f, ThemeScene.LEFT, ThemeKit.figureColor(c), ThemePalette.CAPTION);
            if (!c.note.isEmpty()) scene.text(c.note, x, cy + 50f, ThemeKit.fitSize(c.note, 26f, room), ThemeScene.LEFT, ThemePalette.CAPTION);
        }
        if (!data.footer.isEmpty()) scene.text(data.footer, width / 2f, ThemeKit.BOTTOM - 4f, 22f, ThemeScene.CENTER, ThemePalette.CAPTION);
    }

    private static void gmeter(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float cx = width / 2f, cy = 256f, r = 118f;
        boolean has = gmeterPlot(scene, data, palette, cx, cy, r, 1f, ThemePalette.TRACK, true);
        scene.numberUnit(data.cell(0).text, data.cell(0).unit, cx, 448f, 72f, 28f, ThemeScene.CENTER, has ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
    }

    private static boolean gmeterPlot(ThemeScene scene, ThemeData data, ThemePalette palette, float cx, float cy, float r, float k, int grid, boolean outerRing) {
        float scale = r / 1.2f;
        if (outerRing) scene.arc(cx, cy, r - 3f * k, r + 3f * k, 0f, 360f, grid);
        scene.arc(cx, cy, r * 0.5f - 1.5f * k, r * 0.5f + 1.5f * k, 0f, 360f, grid);
        scene.rect(cx - k, cy - r, 2f * k, 2 * r, grid);
        scene.rect(cx - r, cy - k, 2 * r, 2f * k, grid);
        boolean has = Double.isFinite(data.lateral) && Double.isFinite(data.longitudinal);
        if (has) {
            float x = cx + (float) Math.max(-1.2, Math.min(1.2, data.lateral)) * scale;
            float y = cy - (float) Math.max(-1.2, Math.min(1.2, data.longitudinal)) * scale;
            scene.line(cx, cy, x, y, 4f * k, palette.mid);
            scene.arc(x, y, 0f, 14f * k, 0f, 360f, palette.accent);
            scene.arc(x, y, 0f, 6f * k, 0f, 360f, ThemePalette.TEXT);
        }
        return has;
    }

    private static void compass(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float cx = width / 2f;
        boolean has = Double.isFinite(data.heading);
        float turn = has ? (float) -data.heading : 0f;
        scene.arc(cx, CY, RADIUS - 3f, RADIUS + 3f, 0f, 360f, ThemePalette.TRACK);
        for (int i = 0; i < 72; i++) {
            boolean big = i % 9 == 0, mid = i % 3 == 0;
            scene.radial(cx, CY, turn + i * 5f, RADIUS - (big ? 26f : mid ? 18f : 12f), RADIUS - 4f, big ? 4f : 2f, big ? ThemePalette.TEXT : ThemePalette.FAINT);
        }
        // North: an accent triangle riding the ring, the fixed pointer at the top shows the heading. Without a heading there is
        // nothing to point at, so neither is drawn (no data, no marks).
        if (has) {
            double a = Math.toRadians(turn);
            float s = (float) Math.sin(a), c = (float) -Math.cos(a), r0 = RADIUS + 12f, r1 = RADIUS + 34f;
            scene.triangle(cx + r0 * s, CY + r0 * c, cx + r1 * s - 9f * c, CY + r1 * c + 9f * s, cx + r1 * s + 9f * c, CY + r1 * c - 9f * s, palette.accent);
            scene.triangle(cx - 10f, CY - RADIUS - 30f, cx + 10f, CY - RADIUS - 30f, cx, CY - RADIUS - 12f, palette.light);
        }
        scene.numberUnit(data.headingText, has ? "\u00b0" : "", cx, CY + 22f, 88f, 36f, ThemeScene.CENTER, has ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
        if (has) scene.text(data.headingWord, cx, CY + 68f, 30f, ThemeScene.CENTER, palette.light);
    }

    private static void altitude(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell cell = data.cell(0);
        float cx = width / 2f;
        // Altitude has no scale, so there is nothing to draw but the figure and its unit (the same in Bars).
        scene.numberUnit(cell.text, cell.unit, cx, CY + 32f, ThemeKit.fitSize(cell.text, 120f, 2 * RADIUS - 20f), 34f, ThemeScene.CENTER, cell.present() ? ThemePalette.TEXT : ThemePalette.CAPTION, ThemePalette.CAPTION);
    }

    private static void clock(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float cx = width / 2f;
        boolean has = data.clockSecond >= 0;
        scene.arc(cx, CY, RADIUS - 5f, RADIUS + 5f, 0f, 360f, ThemePalette.TRACK);
        for (int i = 0; i < 60; i++) {
            boolean hour = i % 5 == 0;
            scene.radial(cx, CY, i * 6f, RADIUS + 12f, RADIUS + (hour ? 30f : 20f), hour ? 3f : 2f, hour ? ThemePalette.DIM : ThemePalette.FAINT);
        }
        if (has) scene.arc(cx, CY, RADIUS - 5f, RADIUS + 5f, 0f, Math.max(0.5f, (data.clockSecond % 60) * 6f), palette.accent);
        scene.text(data.clockText, cx, CY + 28f, ThemeKit.fitSize(data.clockText, 96f, 2 * RADIUS - 56f), ThemeScene.CENTER, has ? ThemePalette.TEXT : ThemePalette.CAPTION);
        if (has) scene.text(data.clockSeconds, cx, CY + 72f, 26f, ThemeScene.CENTER, ThemePalette.CAPTION);
    }

    private static void vu(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        if (!data.available) {
            noSignal(scene, data, width / 2f, CY);
            return;
        }
        float usable = width - 2 * ThemeKit.SIDE, r = Math.min(104f, usable / 4f - 10f), stroke = Math.max(12f, r * 0.24f), cy = ThemeKit.CENTER_Y - 18f;
        for (int i = 0; i < 2; i++) {
            ThemeData.Cell cell = data.cell(i);
            float cx = width / 2f + (i == 0 ? -1 : 1) * usable / 4f;
            ThemeKit.ring(scene, cell, palette, cx, cy, r, stroke, true);
            if (cell.present() && cell.value > cell.max - 4) scene.arc(cx, cy, r - stroke / 2f, r + stroke / 2f, ThemeKit.ringAngle(ThemeKit.fraction(cell.max - 4, cell.min, cell.max)), ThemeKit.ringAngle(ThemeKit.position(cell, cell.value)), ThemePalette.HOT);
            scene.text(cell.label, cx, cy + r + stroke / 2f + 42f, 34f, ThemeScene.CENTER, ThemePalette.TEXT);
        }
    }

    /** The audio pages without a signal: no frame, only the words on the plain tile. */
    private static void noSignal(ThemeScene scene, ThemeData data, float cx, float cy) {
        scene.text(data.footer, cx, cy + 10f, 36f, ThemeScene.CENTER, ThemePalette.TEXT);
    }

    private static void spectrum(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        float cx = width / 2f, cy = CY - 10f, inner = 52f, reach = 84f;
        if (!data.bandsValid) {
            noSignal(scene, data, cx, cy);
            return;
        }
        int n = ThemeData.BANDS_COUNT;
        float step = 300f / n, startAngle = -150f;
        for (int i = 0; i < n; i++) {
            float a0 = startAngle + i * step + 3f, a1 = startAngle + (i + 1) * step - 3f;
            double level = data.bands[i];
            scene.arc(cx, cy, inner, inner + 5f, a0, a1, ThemePalette.TRACK);
            float tip = inner + 5f + (float) (reach * Math.max(0.0, Math.min(1.0, level)));
            if (level > 0.02) scene.arc(cx, cy, inner, tip, a0, a1, level > 0.85 ? palette.light : palette.accent);
        }
        // Frequency axis as in the standard page: 60 Hz at the start of the ring, 16 kHz at its end, 1 kHz between.
        double a = Math.toRadians(-150);
        float edge = inner + 5f + reach + 14f;
        scene.text("60", cx + edge * (float) Math.sin(a) - 4f, cy - edge * (float) Math.cos(a) + 24f, 24f, ThemeScene.RIGHT, ThemePalette.CAPTION);
        scene.text("16k", cx - edge * (float) Math.sin(a) + 4f, cy - edge * (float) Math.cos(a) + 24f, 24f, ThemeScene.LEFT, ThemePalette.CAPTION);
        scene.text("1k", cx, cy + 9f, 24f, ThemeScene.CENTER, ThemePalette.CAPTION);
    }

    private static void shift(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell cell = data.cell(0);
        float cx = width / 2f, r = 120f, w = 30f, outer = r + w / 2f;
        int warn = data.stage == 2 ? ThemePalette.HOT : data.stage == 1 ? ThemePalette.WARN : 0;
        cell.color = warn;
        ThemeKit.ring(scene, cell, palette, cx, CY, r, w, false);
        float redStart = ThemeKit.ringAngle((float) data.redline);
        scene.arc(cx, CY, outer + 5f, outer + 11f, redStart, ThemeKit.ringAngle(1f), ThemePalette.HOT);
        ticks(scene, cx, CY, outer + 5f, 8, 1);
        scene.numberUnit(data.speedText, data.speedUnit, cx, CY + 22f, figure(data.speedText, data.speedUnit, 26f, 88f, r, w), 26f, ThemeScene.CENTER, ThemePalette.TEXT, ThemePalette.CAPTION);
        scene.text(data.cue, cx, CY - 56f, ThemeKit.fitSize(data.cue, 30f, 136f), ThemeScene.CENTER, ThemePalette.HOT);
        scene.numberUnit(cell.text, cell.unit, cx, CY + 62f, 32f, 24f, ThemeScene.CENTER, warn != 0 ? warn : ThemePalette.CAPTION, ThemePalette.CAPTION);
        if (data.showScale && !cell.minText.isEmpty()) endLabels(scene, cx, cell.minText, cell.maxText, ThemePalette.CAPTION);
    }

    /**
     * Launch timer: one ring that fills from the segment's start speed to its end speed with the run time inside it, the
     * status under the time and, along the open bottom of the ring, the start speed, the session best and the end speed.
     */
    private static void launch(ThemeScene scene, ThemeData data, ThemePalette palette, ThemeData.Words words, int width) {
        ThemeData.Cell run = data.cell(0), best = data.cell(1);
        float cx = width / 2f;
        boolean has = run.present();
        ThemeKit.ring(scene, run, palette, cx, CY, RADIUS, WIDTH, false);
        scene.numberUnit(run.text, run.unit, cx, CY + 22f, figure(run.text, run.unit, 28f, 88f), 28f, ThemeScene.CENTER, run.text.equals("--") ? ThemePalette.CAPTION : ThemePalette.TEXT, ThemePalette.CAPTION);
        if (!run.tag.isEmpty()) scene.text(run.tag, cx, CY + 62f, ThemeKit.fitSize(run.tag, 24f, 2 * (RADIUS - WIDTH / 2f) - 40f), ThemeScene.CENTER, run.tagColor != 0 ? run.tagColor : ThemePalette.CAPTION);
        scene.text(run.minText, cx - 116f, CY + 142f, 24f, ThemeScene.CENTER, ThemePalette.CAPTION);
        scene.text(run.maxText, cx + 116f, CY + 142f, 24f, ThemeScene.CENTER, ThemePalette.CAPTION);
        float label = ThemeKit.fitSize(best.label, 22f, 70f);
        float gap = 8f, size = 28f;
        float labelWidth = ThemeScene.width(best.label, label), valueWidth = ThemeScene.width(best.text, size) + (best.unit.isEmpty() ? 0f : ThemeScene.width(best.unit, 22f) + 9f);
        float left = cx - (labelWidth + gap + valueWidth) / 2f;
        scene.text(best.label, left, CY + 142f, label, ThemeScene.LEFT, ThemePalette.CAPTION);
        scene.numberUnit(best.text, best.unit, left + labelWidth + gap, CY + 142f, size, 22f, ThemeScene.LEFT, best.text.equals("--") ? ThemePalette.CAPTION : ThemePalette.TEXT, ThemePalette.CAPTION);
    }
}
