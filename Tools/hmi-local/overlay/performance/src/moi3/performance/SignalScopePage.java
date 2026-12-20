package moi3.performance;

import de.vw.mib.graphics.Color4f;
import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.graphics.drawable.DrawableException;
import de.vw.mib.graphics.drawable.shape.PolyLineDrawable;
import de.vw.mib.graphics.drawable.shape.RectangleDrawable;
import de.vw.mib.graphics.font.FontAttribs;
import de.vw.mib.graphics.math.geometry.Point2f;
import de.vw.mib.widgets.AbstractWidget;
import de.vw.mib.widgets.StaticImage;
import de.vw.mib.widgets.TextArea;
import de.vw.mib.widgets.models.TextAreaModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.params.StaticImageParams;
import de.vw.mib.widgets.ui.AbstractWidgetUI;
import moi3.i18n.HmiLanguage;

import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Two independently scaled channels on a shared rolling time axis. */
final class SignalScopePage {
    static final String DEFAULT_FIRST = SignalScopeReadings.DEFAULT_FIRST;
    static final String DEFAULT_SECOND = SignalScopeReadings.DEFAULT_SECOND;
    private static final String UNAVAILABLE = "--";

    private final StaticImage canvas;
    private final TextArea[] names = new TextArea[2], values = new TextArea[2], time = new TextArea[3];
    private final SignalScopeReadings.Signal[] selected = new SignalScopeReadings.Signal[2];
    private final SignalScopeHistory[] history = {new SignalScopeHistory(), new SignalScopeHistory()};
    private volatile long frameTime;
    private volatile int seconds;
    private long languageRevision = -1;
    private boolean active;

    static int signalCount() { return SignalScopeReadings.size(); }
    static String signalId(int index) { return SignalScopeReadings.at(index).id; }
    static int signalIndex(String id) { return SignalScopeReadings.index(id); }
    static String signalLabel(int index) { return SignalScopeReadings.at(index).label(); }
    static Set<String> demand(String first, String second) { return SignalScopeReadings.demand(first, second); }

    static SignalScopePage add(List<AbstractWidget> widgets, int width, int height, int displayPosition, int contentTop,
                               TextAreaModel labelStyle, TextAreaModel valueStyle) {
        return new SignalScopePage(widgets, width, height, displayPosition, contentTop, labelStyle, valueStyle);
    }

    private SignalScopePage(List<AbstractWidget> widgets, int width, int height, int displayPosition, int contentTop,
                            TextAreaModel labelStyle, TextAreaModel valueStyle) {
        int left = displayPosition == 3 ? 100 : 91;
        int right = displayPosition == 0 ? 136 : displayPosition == 5 ? 146 : 110;
        int plotWidth = width - left - right;
        int legendTop = Math.max(130, contentTop);
        int plotTop = legendTop + 83;
        int plotHeight = height - plotTop - 63;
        StaticImageParams params = new StaticImageParams();
        params.width = width;
        params.height = height;
        params.layoutable = false;
        canvas = new StaticImage();
        canvas.init(params, "SignalScope_Chart", 0);
        canvas.setUI(new Chart(left, legendTop, plotTop, plotWidth, plotHeight));
        widgets.add(canvas);

        int valueWidth = plotWidth * 36 / 100;
        for (int channel = 0; channel < names.length; channel++) {
            int y = legendTop + channel * 36;
            names[channel] = label(widgets, "Name_" + channel, "", left + 31, y, plotWidth - valueWidth - 35,
                24, 0, labelStyle);
            values[channel] = label(widgets, "Value_" + channel, UNAVAILABLE, left + plotWidth - valueWidth, y,
                valueWidth, 24, 2, valueStyle);
        }
        int timeWidth = plotWidth / 3;
        for (int index = 0; index < time.length; index++) {
            time[index] = label(widgets, "Time_" + index, "", left + index * timeWidth, plotTop + plotHeight + 4,
                index == 2 ? plotWidth - index * timeWidth : timeWidth, 22, index, labelStyle);
        }
    }

    private static TextArea label(List<AbstractWidget> widgets, String name, String text, int x, int y, int width,
                                  int size, int alignment, TextAreaModel template) {
        TextArea widget = PerformancePage.text("SignalScope_" + name, text, x, y, width, 35, template, false);
        FontAttribs font = new FontAttribs(widget.get_font());
        font.setSize(size);
        widget.set_font(font);
        widget.set_alignmentHorizontal(alignment);
        widget.set_alignmentVertical(1);
        widget.set_baselineOffset(0);
        widget.set_shorten(true);
        widgets.add(widget);
        return widget;
    }

    void tick(Map<?, ?> feed, String first, String second, int duration, long nowMillis) {
        long revision = HmiLanguage.revision();
        int window = Math.max(1, Math.min(SignalScopeHistory.MAX_SECONDS, duration));
        updateChannel(0, first, feed, nowMillis, revision);
        updateChannel(1, second, feed, nowMillis, revision);
        if (window != seconds) {
            time[0].set_text(elapsed(window * 2));
            time[1].set_text(elapsed(window));
            time[2].set_text("0 s");
            seconds = window;
        }
        active = true;
        languageRevision = revision;
        frameTime = nowMillis;
        canvas.repaint();
    }

    private static String elapsed(int halfSeconds) {
        return "−" + halfSeconds / 2 + (halfSeconds % 2 == 0 ? " s" : ".5 s");
    }

    private void updateChannel(int channel, String id, Map<?, ?> feed, long now, long revision) {
        SignalScopeReadings.Signal signal = SignalScopeReadings.find(id);
        if (signal != selected[channel] || revision != languageRevision) {
            selected[channel] = signal;
            names[channel].set_text(signal == null ? "" : signal.label());
        }
        SignalScopeReadings.Reading reading = signal == null || feed == null ? null : signal.read(feed);
        history[channel].sample(id, reading, now);
        String text = reading == null ? UNAVAILABLE : reading.display();
        if (!text.equals(values[channel].get_text())) values[channel].set_text(text);
    }

    void pause() {
        if (!active) return;
        active = false;
        for (int channel = 0; channel < history.length; channel++) {
            history[channel].pause();
            values[channel].set_text(UNAVAILABLE);
        }
        canvas.repaint();
    }

    void snapshot(Properties status, String prefix) {
        status.setProperty(prefix + "scope.visible", Boolean.toString(active));
        status.setProperty(prefix + "scope.seconds", Integer.toString(seconds));
        snapshotChannel(status, prefix + "scope.first", 0);
        snapshotChannel(status, prefix + "scope.second", 1);
    }

    private void snapshotChannel(Properties status, String key, int channel) {
        SignalScopeReadings.Signal signal = selected[channel];
        status.setProperty(key, signal == null ? "" : signal.id);
        status.setProperty(key + "Samples", Integer.toString(history[channel].visibleSamples(frameTime, seconds)));
        status.setProperty(key + "Readout", values[channel].get_text());
    }

    private final class Chart extends AbstractWidgetUI {
        private static final int GRID = 0xFF8994A0;
        private static final int SECONDARY = 0xFFF3F4F6;
        private final int left, legendTop, top, width, height;
        private RectangleDrawable rectangle;
        private PolyLineDrawable stroke;
        private float[] xs, ys;

        Chart(int left, int legendTop, int top, int width, int height) {
            this.left = left;
            this.legendTop = legendTop;
            this.top = top;
            this.width = width;
            this.height = height;
        }

        @Override public void paint(Graphics3D graphics, ViewModel view, WidgetModel widget, Rectangle clip,
                                    Rectangle bounds, boolean debug, float alpha, int effect) {
            if (width <= 0 || height <= 0) return;
            int accent = ShiftLightTheme.accentColor();
            long now = frameTime;
            int window = seconds;
            int look = TileTheme.chrome(PerformancePage.SIGNAL_SCOPE);
            try {
                if (rectangle == null) rectangle = graphics.getDrawableManager().createRectangleDrawable();
                if (stroke == null) stroke = graphics.getDrawableManager().createPolyLineDrawable();
                rect(left, legendTop + 16, 23, 3, accent, alpha);
                rect(left, legendTop + 52, 23, 3, look == 0 ? SECONDARY : ThemePalette.TEXT, alpha);
                grid(alpha, look);
                if (window > 0) {
                    if (xs == null) {
                        xs = new float[SignalScopeHistory.CAPACITY];
                        ys = new float[SignalScopeHistory.CAPACITY];
                    }
                    trace(0, now, window, accent, alpha, look);
                    trace(1, now, window, look == 0 ? SECONDARY : ThemePalette.TEXT, alpha, look);
                }
            } catch (DrawableException failure) {
                logDrawableError(failure);
            } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
                if (look == 0) throw failure;
                TileTheme.chromeFailed(PerformancePage.SIGNAL_SCOPE, failure);
            }
        }

        /**
         * Standard keeps the factory-style grid. Ring draws only the major lines in a brighter tone; Bars keeps the
         * vertical divisions and draws the horizontal ones as brighter rules.
         */
        private void grid(float alpha, int look) throws DrawableException {
            int color = look == 0 ? GRID : ThemePalette.FAINT;
            for (int division = 0; division <= 8; division++) {
                int x = left + division * width / 8;
                boolean major = division % 4 == 0;
                if (look == TileThemeSettings.THEME_RING && !major) continue;
                rect(x, top, 1, height, color, alpha * (major ? .70f : .32f));
            }
            for (int division = 0; division <= 4; division++) {
                int y = top + division * height / 4;
                boolean major = division % 2 == 0;
                if (look == TileThemeSettings.THEME_RING && !major) continue;
                rect(left, y, width + 1, look == TileThemeSettings.THEME_BARS ? 2 : 1, color, alpha * (major || look == TileThemeSettings.THEME_BARS ? .70f : .32f));
            }
        }

        private void trace(int channel, long now, int window, int color, float alpha, int look) throws DrawableException {
            int count = history[channel].project(now, window, width, xs, ys);
            int start = 0;
            for (int point = 0; point <= count; point++) {
                if (point < count && !Float.isNaN(xs[point])) continue;
                int length = point - start;
                if (length == 1) {
                    Point2f pixel = point(start, channel);
                    rect(Math.round(pixel.x) - 1, Math.round(pixel.y) - 1, 3, 3, color, alpha);
                } else if (length > 1) {
                    Point2f[] path = new Point2f[length];
                    for (int i = 0; i < length; i++) path[i] = point(start + i, channel);
                    stroke.setClosed(false);
                    stroke.setCoordinates2D(path);
                    stroke.setStrokeWidth(look == TileThemeSettings.THEME_RING ? 5 : 3);
                    stroke.setColor(new Color4f(color));
                    stroke.setAlpha(alpha);
                    stroke.draw();
                }
                start = point + 1;
            }
        }

        private Point2f point(int index, int channel) {
            float lane = height / 2f;
            return new Point2f(left + 2 + xs[index] * (width - 4),
                top + lane * channel + 7 + (1f - ys[index]) * (lane - 14));
        }

        private void rect(int x, int y, int w, int h, int color, float alpha) throws DrawableException {
            rectangle.set(x, y, w, h);
            rectangle.setColor(new Color4f(color));
            rectangle.setAlpha(alpha);
            rectangle.draw();
        }

        @Override public void deInit() {
            disposeDrawable(stroke);
            disposeDrawable(rectangle);
            stroke = null;
            rectangle = null;
            xs = ys = null;
            super.deInit();
        }
    }
}
