package moi3.performance;

import de.vw.mib.widgets.TextArea;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * Entry point of the optional tile theme (Standard / Ring / Bars). The pages call update() and fast() from their own
 * refresh; with the default Standard theme and no panel built, both return false after reading one int, nothing is
 * constructed and the standard page runs exactly as before.
 *
 * Failure safety: everything the theme does for a page runs inside one guard. When building the themed look, reading
 * the data, laying it out or painting it fails, the failure is logged once, the page's standard widgets are shown
 * again and the page falls back to the standard look for the rest of the session (a latch per page kind); the guard
 * returns false so the very same tick continues on the standard path. Nothing escapes into the tile runtime tick,
 * which would disable all tiles. Restoring the standard look is complete and independent per widget: each step has
 * its own guard, so one widget that refuses cannot leave the page half hidden. An OutOfMemoryError in the theme path
 * is answered the same way and additionally releases the page's theme objects; only the errors that must not be
 * swallowed (StackOverflowError, ThreadDeath and the like) are rethrown.
 *
 * Changing the theme in the settings applies on the next refresh tick of each page (about a second), without
 * rebuilding the page: the themed widgets are built once per page, shown or hidden afterwards, and released with the
 * page, so switching back and forth does not leak widgets.
 */
final class TileTheme {
    static final ThemeData.Words WORDS = TileText::text;
    private static final int KINDS = 64;
    private static final AtomicIntegerArray failed = new AtomicIntegerArray(KINDS);

    private TileTheme() {
    }

    /** True when the theme draws this page now: the caller must skip its standard update for this tick. */
    static boolean update(PerformancePage.PerformanceItem item) {
        return run(item);
    }

    /** Same for the fast (10 Hz) readings path. */
    static boolean fast(PerformancePage.PerformanceItem item) {
        return run(item);
    }

    /**
     * Theme mode for the pages that keep their layout and only change their chrome (Signal Scope, Picture Frame):
     * Standard (0) when the setting is Standard or the page already failed in a themed paint. Never throws.
     */
    static int chrome(int kind) {
        try {
            return failed(kind) ? TileThemeSettings.THEME_STANDARD : TileThemeSettings.tileTheme();
        } catch (RuntimeException | LinkageError | OutOfMemoryError unreadable) {
            return TileThemeSettings.THEME_STANDARD;
        }
    }

    /** A chrome-only page failed while themed: latch it to Standard for the session and log once. */
    static void chromeFailed(int kind, Throwable failure) {
        TileFailures.check(failure);
        if (kind >= 0 && kind < KINDS) failed.set(kind, 1);
        TileFailures.once("chrome kind=" + kind, "tile theme chrome kind=" + kind + " fell back to the standard look", failure);
    }

    static boolean failed(int kind) {
        return kind >= 0 && kind < KINDS && failed.get(kind) != 0;
    }

    /** Test hook: clears the latches. */
    static void resetFailures() {
        for (int i = 0; i < KINDS; i++) failed.set(i, 0);
    }

    private static boolean run(PerformancePage.PerformanceItem item) {
        ThemePanel panel = item.theme;
        int mode;
        try {
            mode = TileThemeSettings.tileTheme();
        } catch (RuntimeException unreadable) {
            mode = TileThemeSettings.THEME_STANDARD;   // a damaged settings file must not break the tick: Standard
        }
        if (panel == null && mode == TileThemeSettings.THEME_STANDARD) return false;
        try {
            int kind = item.kind;
            if (kind < 0 || kind >= KINDS || !ThemeLayouts.supports(kind)) return false;
            if (failed.get(kind) != 0) {
                if (item.themeHidden) restore(item);
                return false;
            }
            if (mode == TileThemeSettings.THEME_STANDARD) {
                if (item.themeHidden) restore(item);
                return false;
            }
            boolean face = faceMode(item, mode);
            boolean instrumentFace = mode == TileThemeSettings.THEME_RING && ThemeLayouts.instrumentFace(kind)
                && TileThemeSettings.dialFace() != DialFace.BLANK;
            if (panel == null) panel = attach(item);
            if (!item.themeHidden) activate(item, panel, face);
            else hideClassic(item, face);
            applyFace(item, face);
            if (item.isLoading()) return true;
            item.themeTick();
            hideClassic(item, face);   // the shift light logic may show its prompt again
            panel.palette.set(ShiftLightTheme.accentColor(), TileThemeSettings.stateColors() == TileThemeSettings.STATES_ACCENT);
            long now = System.nanoTime() / 1000000L;
            if (!ThemeReadings.fill(kind, item, panel.data, WORDS, panel.palette, panel.state, now))
                throw new IllegalStateException("no themed layout for kind " + kind);
            boolean repaint = false;
            float size = 0f, cx = 0f, cy = 0f;
            int top = item.title == null ? 0 : DialLayout.topBelowTitle(item.title.get_y(), item.title.get_height(), item.title.get_lineSpacing());
            if (face) {
                // The ring and the scale numbers share the axis of the dial; the ring sits on the dial, in canvas coordinates.
                ThemeReadings.faceAxis(kind, panel.data);
                repaint = faceLabels(item, panel.data.cell(0));
                size = item.dial.get_height();
                // The canvas (themeX) and the dial carry the same display-0 shift of the gate, so the dial centre relative to the
                // canvas is the page's own centring (DialLayout.x), whatever that shift is.
                cx = DialLayout.x(item.themeWidth, Math.round(size)) + size / 2f;
                cy = item.dial.get_y() + size / 2f;
            } else if (instrumentFace) {
                int diameter = DialLayout.size(item.themeWidth, item.get_height(), top);
                size = diameter;
                cx = DialLayout.x(item.themeWidth, diameter) + size / 2f;
                cy = DialLayout.y(item.get_height(), top, diameter) + size / 2f;
            }
            if (panel.refresh(mode == TileThemeSettings.THEME_BARS, item.get_width(), item.get_height(), top, size, cx, cy, item.pageDots)) repaint = true;
            if (repaint) item.repaint();
            return true;
        } catch (Throwable failure) {
            giveUp(item, failure);
            return false;
        }
    }

    /** Ring on a dial face now: Ring theme, a face chosen in the settings and a single-value dial page (see ThemeLayouts.faceMode). */
    private static boolean faceMode(PerformancePage.PerformanceItem item, int mode) {
        return item.dial != null && ThemeLayouts.faceMode(mode, item.kind, TileThemeSettings.dialFace(), item.dial.getUI() instanceof VectorInstrumentsUI);
    }

    /** The widgets of the standard dial that the face mode keeps visible: the dial itself (the face) and its scale numbers. */
    private static boolean faceWidget(PerformancePage.PerformanceItem item, WidgetModel widget) {
        return widget == item.dial || isScaleLabel(item, widget);
    }

    /** One of the scale numbers of the standard dial. */
    private static boolean isScaleLabel(PerformancePage.PerformanceItem item, WidgetModel widget) {
        WidgetModel[] labels = item.dialLabels;
        if (labels != null) for (int i = 0; i < labels.length; i++) if (labels[i] == widget) return true;
        return false;
    }

    /**
     * Puts the standard dial in or out of face-only mode. In: the dial draws its face and marks (nothing else) and shows, with
     * its scale numbers when Show values is on; out: the dial goes back to its full look (it is hidden by hideClassic, or restored).
     */
    private static void applyFace(PerformancePage.PerformanceItem item, boolean face) {
        if (face) {
            if (!item.dial.is_visible()) item.dial.set_visible(true);
            boolean show = TileThemeSettings.showValues();
            WidgetModel[] labels = item.dialLabels;
            if (labels != null) for (int i = 0; i < labels.length; i++) if (labels[i].is_visible() != show) labels[i].set_visible(show);
            if (((VectorInstrumentsUI) item.dial.getUI()).setFaceOnly(true)) item.dial.repaint();
            item.themeFace = true;
        } else if (item.themeFace) {
            item.themeFace = false;
            item.themeAxisMin = item.themeAxisMax = Double.NaN;
            if (item.dial != null && item.dial.getUI() instanceof VectorInstrumentsUI && ((VectorInstrumentsUI) item.dial.getUI()).setFaceOnly(false)) item.dial.repaint();
        }
    }

    /** Writes the five scale numbers from the axis of the themed cell, only when the axis (and so the text) changes; returns whether it did. */
    static boolean faceLabels(PerformancePage.PerformanceItem item, ThemeData.Cell cell) {
        TextArea[] labels = item.dialLabels;
        if (labels == null || (item.themeAxisMin == cell.min && item.themeAxisMax == cell.max && item.themeAxisBands == cell.consumptionBands)) return false;
        item.themeAxisMin = cell.min;
        item.themeAxisMax = cell.max;
        item.themeAxisBands = cell.consumptionBands;
        boolean changed = false;
        for (int i = 0; i < labels.length; i++) {
            double value = cell.min + (cell.max - cell.min) * i / (labels.length - 1);
            if (item.kind == VehicleReadings.ENGINE_SPEED) value /= 1000;   // the tachometer scale is in thousands of rpm
            String text = ThemeKit.faceScale(value);
            if (cell.consumptionBands && i == labels.length - 1) text += "+";
            if (!text.equals(labels[i].get_text())) {
                labels[i].set_text(text);
                changed = true;
            }
        }
        return changed;
    }

    /** Builds the themed widgets once and adds them to the page; a page that is already shown gets them initialised and activated like upstream late additions. */
    private static ThemePanel attach(PerformancePage.PerformanceItem item) {
        ArrayList<WidgetModel> widgets = new ArrayList<WidgetModel>();
        ThemePanel panel = ThemePanel.create(item.kind, item.themeWidth, item.themeX, item.themeStyles.unit, item.themeDisplay, widgets);
        WidgetModel[] classic = item.content.getChildren();
        WidgetModel[] all = java.util.Arrays.copyOf(classic, classic.length + widgets.size());
        for (int i = 0; i < widgets.size(); i++) all[classic.length + i] = widgets.get(i);
        item.themeClassic = classic;
        item.themeShown = new boolean[classic.length];
        item.theme = panel;
        item.content.setChildren(all);
        ViewModel view = item.content.getView();
        if (view != null) {
            boolean activated = view.is_activated();
            for (WidgetModel widget : widgets) {
                widget.init(view);
                if (activated) widget.activate();
            }
        }
        return panel;
    }

    /**
     * Remembers which standard widgets are shown, hides them and shows the themed panel. Ring on a dial face (face) keeps two
     * widgets of the standard dial visible: the dial itself, which is the face, and its scale numbers.
     */
    private static void activate(PerformancePage.PerformanceItem item, ThemePanel panel, boolean face) {
        WidgetModel[] classic = item.themeClassic;
        for (int i = 0; i < classic.length; i++) item.themeShown[i] = classic[i].is_visible();
        item.themeHidden = true;   // from here on a failure restores the standard widgets
        for (int i = 0; i < classic.length; i++) if (!face || !faceWidget(item, classic[i])) classic[i].set_visible(false);
        panel.show();
    }

    /** The standard code paths may show a widget again (scale labels, level rows); keep them hidden while themed (on a dial face: all but the dial and its scale numbers). */
    private static void hideClassic(PerformancePage.PerformanceItem item, boolean face) {
        WidgetModel[] classic = item.themeClassic;
        for (int i = 0; i < classic.length; i++) if (classic[i].is_visible() && (!face || !faceWidget(item, classic[i]))) classic[i].set_visible(false);
    }

    /**
     * Brings the standard look back completely: the standard widgets first (each in its own guard), then the themed
     * panel is hidden, then the page's caches are reset. Safe to call at any point and more than once.
     */
    private static void restore(PerformancePage.PerformanceItem item) {
        try {
            // The dial leaves its face-only mode first, so the standard look draws its needle and arc again.
            item.themeFace = false;
            if (item.dial != null && item.dial.getUI() instanceof VectorInstrumentsUI && ((VectorInstrumentsUI) item.dial.getUI()).setFaceOnly(false)) item.dial.repaint();
        } catch (Throwable failure) {
            TileFailures.check(failure);
            TileFailures.once("restore dial", "tile theme could not leave the face-only dial", failure);
        }
        WidgetModel[] classic = item.themeClassic;
        boolean[] shown = item.themeShown;
        if (classic != null && shown != null) {
            for (int i = 0; i < classic.length && i < shown.length; i++) {
                if (isScaleLabel(item, classic[i])) {
                    // A scale number is shown by the Show values setting as it is now, not as it was when the theme took over.
                    try {
                        classic[i].set_visible(TileThemeSettings.showValues());
                    } catch (Throwable failure) {
                        TileFailures.check(failure);
                        TileFailures.once("restore scale number", "tile theme could not set a scale number again", failure);
                    }
                    continue;
                }
                if (!shown[i]) continue;
                try {
                    classic[i].set_visible(true);
                } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
                    TileFailures.once("restore widget", "tile theme could not show a standard widget again", failure);
                }
            }
        }
        ThemePanel panel = item.theme;
        if (panel != null) {
            try {
                panel.hideAll();
            } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
                TileFailures.once("restore panel", "tile theme panel could not be hidden", failure);
            }
        }
        item.themeHidden = false;
        try {
            item.themeRestored();
        } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
            TileFailures.once("restore page", "tile theme could not reset the standard page", failure);
        }
    }

    /** Frees the theme objects of a page that ran out of memory: its widgets leave the page and the GPU buffers are disposed. */
    private static void release(PerformancePage.PerformanceItem item) {
        ThemePanel panel = item.theme;
        WidgetModel[] classic = item.themeClassic;
        try {
            if (classic != null) item.content.setChildren(classic);
        } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
            TileFailures.once("release widgets", "tile theme widgets could not be removed", failure);
        }
        try {
            if (panel != null) panel.release();
        } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
            TileFailures.once("release panel", "tile theme panel could not be released", failure);
        }
        item.theme = null;
        item.themeClassic = null;
        item.themeShown = null;
    }

    private static void giveUp(PerformancePage.PerformanceItem item, Throwable failure) {
        TileFailures.check(failure);   // only the failures a tile must not survive leave here
        int kind = item.kind;
        try {
            if (kind >= 0 && kind < KINDS) failed.set(kind, 1);
            TileFailures.once("page kind=" + kind, "tile theme page kind=" + kind + " fell back to the standard look", failure);
        } catch (RuntimeException | LinkageError | OutOfMemoryError logging) {
            // the latch is what matters
        }
        if (item.themeHidden || item.theme != null) restore(item);
        if (failure instanceof OutOfMemoryError) release(item);
    }
}
