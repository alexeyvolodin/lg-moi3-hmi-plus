package moi3.performance;

import de.vw.mib.graphics.Color;
import de.vw.mib.graphics.font.FontAttribs;
import de.vw.mib.graphics.image.Image;
import de.vw.mib.widgets.StaticImage;
import de.vw.mib.widgets.TextArea;
import de.vw.mib.widgets.models.TextAreaModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.params.TextAreaParams;
import de.vw.mib.widgets.ui.TextAreaUI;
import java.util.List;
import moi3.i18n.HmiLanguage;

/**
 * Car adapter of one themed tile page: a canvas widget that draws the ThemeScene strips as GPU meshes and a pool of
 * text areas for the labels. Only constructed when a theme other than Standard is on.
 */
final class ThemePanel {
    private static final int TEXT_BOX = 440;
    final int kind, width, display;
    final StaticImage canvas;
    private final StaticImage instrumentArtwork;
    private DialFace artworkFace;
    private boolean artworkAvailable;
    final TextArea[] texts = new TextArea[ThemeScene.MAX_LABELS];
    final ThemeScene scene = new ThemeScene();
    final ThemeData data = new ThemeData();
    final ThemePalette palette = new ThemePalette();
    final ThemeReadings.State state = new ThemeReadings.State();
    private final ThemeCanvas ui = new ThemeCanvas();
    private final String[] shownText = new String[ThemeScene.MAX_LABELS];
    private final int[] shownSize = new int[ThemeScene.MAX_LABELS], shownColor = new int[ThemeScene.MAX_LABELS], shownAlign = new int[ThemeScene.MAX_LABELS];
    private final int[] shownX = new int[ThemeScene.MAX_LABELS], shownY = new int[ThemeScene.MAX_LABELS];
    private final boolean[] shownVisible = new boolean[ThemeScene.MAX_LABELS];
    private final float[] fit = new float[4];
    private boolean active, built;
    private long lastSignature;

    private ThemePanel(int kind, int width, int x, TextAreaModel labelStyle, int display) {
        this.kind = kind;
        this.width = width;
        this.display = display;
        instrumentArtwork = ThemeLayouts.instrumentFace(kind)
            ? ClusterPixelControl.image("Theme_InstrumentFace", new Image(), Color.WHITE, x, 0, 0, 0) : null;
        if (instrumentArtwork != null) instrumentArtwork.set_visible(false);
        canvas = ClusterPixelControl.image("Theme_Canvas", new Image(), Color.WHITE, x, 0, width, ThemeFit.DESIGN_HEIGHT);
        canvas.setUI(ui);
        canvas.set_visible(false);
        for (int i = 0; i < texts.length; i++) {
            TextAreaParams params = FactoryTextStyles.copy(labelStyle);
            params.x = x;
            params.y = 0;
            params.width = TEXT_BOX;
            params.height = 40;
            params.text = "";
            params.font = new FontAttribs(ThemeScene.FONT, 20, 0);
            params.alignmentHorizontal = 0;
            params.alignmentVertical = 1;
            params.baselineOffset = 0;
            params.shorten = false;
            params.visible = false;
            TextArea text = new TextArea();
            text.init(params, "Theme_Text_" + i, 0);
            text.setUI(new TextAreaUI());
            texts[i] = text;
            shownSize[i] = 20;
            shownColor[i] = 1;
            shownX[i] = Integer.MIN_VALUE;
            shownY[i] = Integer.MIN_VALUE;
        }
    }

    /** Builds the panel and adds its widgets (canvas first, then the label pool) to out. */
    static ThemePanel create(int kind, int width, int x, TextAreaModel labelStyle, int display, List<WidgetModel> out) {
        ThemePanel panel = new ThemePanel(kind, width, x, labelStyle, display);
        if (panel.instrumentArtwork != null) out.add(panel.instrumentArtwork);
        out.add(panel.canvas);
        for (TextArea text : panel.texts) out.add(text);
        return panel;
    }

    boolean active() {
        return active;
    }

    /** Widgets this panel adds to its page: the canvas and the label pool. */
    int widgetCount() {
        return 1 + texts.length + (instrumentArtwork == null ? 0 : 1);
    }

    /** Shows the canvas; the flag is set only once the canvas accepted it, so a failure leaves the panel inactive. */
    void show() {
        canvas.set_visible(true);
        active = true;
    }

    /**
     * Hides the canvas and every label, each in its own guard (one widget that refuses must not leave the others up),
     * whatever this panel believes it showed. Never throws what the theme can survive.
     */
    void hideAll() {
        active = false;
        try {
            canvas.set_visible(false);
        } catch (RuntimeException | LinkageError failure) {
            TileFailures.once("hide canvas", "tile theme canvas could not be hidden", failure);
        }
        if (instrumentArtwork != null) {
            try {
                instrumentArtwork.set_visible(false);
            } catch (RuntimeException | LinkageError failure) {
                TileFailures.once("hide instrument face", "tile theme instrument face could not be hidden", failure);
            }
        }
        for (int i = 0; i < texts.length; i++) {
            try {
                if (shownVisible[i] || texts[i].is_visible()) texts[i].set_visible(false);
            } catch (RuntimeException | LinkageError failure) {
                TileFailures.once("hide label", "tile theme label could not be hidden", failure);
            }
            shownVisible[i] = false;
        }
        built = false;
    }

    /** Frees what the panel holds on the GPU (out of memory recovery). */
    void release() {
        active = false;
        built = false;
        try {
            ui.deInit();
        } catch (RuntimeException | LinkageError failure) {
            TileFailures.once("release canvas", "tile theme canvas could not be released", failure);
        }
    }

    /**
     * Draws the data into the scene, fits it into the leaning tile of this panel's display slot and updates the
     * widgets. Throws when the scene is not usable (not finite, a label refused, outside the tile, canvas failed), so
     * the caller falls back to the standard look.
     */
    boolean refresh(boolean bars, int itemWidth, int itemHeight, int top) {
        return refresh(bars, itemWidth, itemHeight, top, 0f, 0f, 0f, true);
    }

    /**
     * Same, with the ring on a dial face when faceSize > 0: the ring is built on the dial (centre faceX, faceY and diameter
     * faceSize, in the coordinates of the canvas) and not fitted into the leaning tile: the face is the standard dial, which
     * already sits where the standard page puts it. pageDots tells whether the tile shows page dots (it decides the room the
     * fit keeps for them, see ThemeFit.compute; a face is not fitted).
     */
    boolean refresh(boolean bars, int itemWidth, int itemHeight, int top, float faceSize, float faceX, float faceY, boolean pageDots) {
        boolean face = faceSize > 0f && !bars;
        DialFace instrumentFace = face && instrumentArtwork != null ? TileThemeSettings.dialFace() : DialFace.BLANK;
        int w = itemWidth > 0 ? itemWidth : width, h = itemHeight > 0 ? itemHeight : ThemeFit.DESIGN_HEIGHT;
        if (ui.failed()) throw new IllegalStateException("canvas failed");
        // Nothing the scene depends on changed since the last build: keep what is on screen.
        // The language revision is part of the signature: captions the builders resolve themselves (the "max" word, the g-meter
        // axis names) are not in the data, and must change with a language change even when the readings do not.
        long signature = ThemeData.mix(data.signature(), HmiLanguage.revision());
        signature = ThemeData.mix(signature, palette.accent);
        signature = ThemeData.mix(signature, palette.light);
        signature = ThemeData.mix(signature, palette.mid);
        signature = ThemeData.mix(signature, palette.accentStates() ? 1 : 0);
        signature = ThemeData.mix(signature, (bars ? 1 : 0) + 2 * w + 0x10000L * h);
        signature = ThemeData.mix(ThemeData.mix(signature, top), display);
        if (!face) signature = ThemeData.mix(signature, pageDots ? 1 : 0);
        if (face) {
            signature = ThemeData.mix(signature, 0x46414345L);
            signature = ThemeData.mix(signature, Float.floatToIntBits(faceSize));
            signature = ThemeData.mix(signature, Float.floatToIntBits(faceX));
            signature = ThemeData.mix(signature, Float.floatToIntBits(faceY));
            signature = ThemeData.mix(signature, instrumentFace.ordinal());
        }
        if (built && signature == lastSignature) return false;
        if (canvas.get_width() != w) canvas.set_width(w);
        if (canvas.get_height() != h) canvas.set_height(h);
        boolean instrumentFaceReady = applyInstrumentArtwork(instrumentFace, faceSize, faceX, faceY);
        if (instrumentFaceReady) {
            ThemeRing.buildInstrumentFace(scene, data, palette, instrumentFace, faceX, faceY, faceSize);
        } else if (face && instrumentArtwork == null) {
            ThemeRing.buildFace(scene, data, palette, TileTheme.WORDS, faceX, faceY, faceSize);   // no fit: the dial is where the standard page has it
        } else {
            if (bars) ThemeBars.build(scene, data, palette, TileTheme.WORDS, w);
            else ThemeRing.build(scene, data, palette, TileTheme.WORDS, w);
            ThemeFit.compute(w, h, top, display, bars, data.layout, pageDots, fit);
            scene.transform(fit[0], fit[1], fit[2], fit[3]);
        }
        if (!scene.finite() || !scene.within(w, h, 40f)) throw new IllegalStateException("themed layout " + data.layout + " is not usable");
        boolean changed = ui.publish(scene);
        if (changed) canvas.repaint();
        boolean labels = applyLabels();
        lastSignature = signature;
        built = true;
        return labels || changed;
    }

    /** Positions the same selected artwork as the standard dial, behind the Ring instrument's scene. */
    private boolean applyInstrumentArtwork(DialFace face, float size, float cx, float cy) {
        if (instrumentArtwork == null) return false;
        if (face != artworkFace) {
            artworkFace = face;
            Image image = TileIcons.dialFace(face);
            artworkAvailable = image != null;
            instrumentArtwork.set_image(artworkAvailable ? image : new Image());
        }
        boolean visible = face != DialFace.BLANK && artworkAvailable;
        if (visible) {
            int diameter = Math.round(size);
            int x = canvas.get_x() + Math.round(cx - size / 2f), y = Math.round(cy - size / 2f);
            if (instrumentArtwork.get_x() != x) instrumentArtwork.set_x(x);
            if (instrumentArtwork.get_y() != y) instrumentArtwork.set_y(y);
            if (instrumentArtwork.get_width() != diameter) instrumentArtwork.set_width(diameter);
            if (instrumentArtwork.get_height() != diameter) instrumentArtwork.set_height(diameter);
        }
        if (instrumentArtwork.is_visible() != visible) instrumentArtwork.set_visible(visible);
        return visible || face.vectorFill();
    }

    private boolean applyLabels() {
        boolean changed = false;
        int origin = canvas.get_x();
        for (int i = 0; i < texts.length; i++) {
            TextArea text = texts[i];
            if (i < scene.labelCount) {
                ThemeScene.Label label = scene.labels[i];
                int height = ThemeScene.lineHeight(label.size);
                float left = label.align == ThemeScene.RIGHT ? label.x - TEXT_BOX : label.align == ThemeScene.CENTER ? label.x - TEXT_BOX / 2f : label.x;
                int x = origin + Math.round(left);
                int y = Math.round(ThemeScene.lineCenter(label.base, label.size) - height / 2f);
                if (!label.text.equals(shownText[i])) {
                    text.set_text(label.text);
                    shownText[i] = label.text;
                    changed = true;
                }
                if (shownSize[i] != label.size) {
                    text.set_font(new FontAttribs(ThemeScene.FONT, label.size, 0));
                    text.set_height(height);
                    shownSize[i] = label.size;
                    changed = true;
                }
                if (shownColor[i] != label.argb) {
                    text.set_colorForeground(new Color(label.argb));
                    shownColor[i] = label.argb;
                    changed = true;
                }
                if (shownAlign[i] != label.align) {
                    text.set_alignmentHorizontal(label.align);
                    shownAlign[i] = label.align;
                    changed = true;
                }
                if (shownX[i] != x || shownY[i] != y) {
                    text.set_x(x);
                    text.set_y(y);
                    shownX[i] = x;
                    shownY[i] = y;
                    changed = true;
                }
                if (!shownVisible[i]) {
                    text.set_visible(true);
                    shownVisible[i] = true;
                    changed = true;
                }
            } else if (shownVisible[i]) {
                text.set_visible(false);
                shownVisible[i] = false;
                changed = true;
            }
        }
        return changed;
    }
}
