package moi3.performance;

import de.vw.mib.graphics.Color4f;
import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.graphics.drawable.DrawableException;
import de.vw.mib.graphics.drawable.shape.PolyLineDrawable;
import de.vw.mib.graphics.drawable.shape.RectangleDrawable;
import de.vw.mib.graphics.math.geometry.Point2f;
import de.vw.mib.widgets.AbstractWidget;
import de.vw.mib.widgets.StaticImage;
import de.vw.mib.widgets.TextArea;
import de.vw.mib.widgets.models.TextAreaModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.params.StaticImageParams;
import de.vw.mib.widgets.ui.AbstractWidgetUI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import moi3.i18n.HmiLanguage;

/** Host metrics rendered inside the shared factory tile. */
final class HmiMonitorPage {
    private static final String[] METRICS = {"cpu", "memory", "storage", "heap"};
    private static final String UNAVAILABLE = "\u2014";
    private static final ScheduledThreadPoolExecutor WORKER = new ScheduledThreadPoolExecutor(1, work -> {
        Thread thread = new Thread(work, "moi3-hmi-monitor");
        thread.setDaemon(true);
        return thread;
    });
    private static HmiMonitorReadings sampler;
    private static ScheduledFuture<?> sampling;
    private static volatile HmiMonitorReadings.Snapshot latest = HmiMonitorReadings.EMPTY;

    static {
        WORKER.setRemoveOnCancelPolicy(true);
    }

    private HmiMonitorPage() { }

    /** Latest sample of the shared sampler (read by the optional tile theme). */
    static HmiMonitorReadings.Snapshot latestSnapshot() { return latest; }

    static synchronized void visible(boolean visible) {
        if (visible == (sampler != null)) return;
        if (!visible) {
            sampling.cancel(false);
            sampling = null;
            sampler = null;
            latest = HmiMonitorReadings.EMPTY;
            return;
        }
        boolean onCar = Boolean.getBoolean("moi3.oncar");
        Path root = onCar ? Paths.get("/") : Paths.get(System.getProperty("moi3.local.root", ""),
            "tmp", "moi3-hmi-monitor");
        final HmiMonitorReadings active = new HmiMonitorReadings(root.resolve("proc"), root.resolve("vw"));
        sampler = active;
        sampling = WORKER.scheduleWithFixedDelay(() -> sample(active), 0, 1, TimeUnit.SECONDS);
    }

    private static void sample(HmiMonitorReadings active) {
        HmiMonitorReadings.Snapshot next = active.sample();
        synchronized (HmiMonitorPage.class) {
            if (sampler == active) latest = next;
        }
    }

    private static synchronized boolean workerActive() {
        return sampler != null;
    }

    static Face add(List<AbstractWidget> widgets, int width, int height, int displayPosition,
                    TextAreaModel title, TextAreaModel unitStyle, TextAreaModel valueStyle) {
        // The first viewport is cropped from a wider canvas. Its diagonal is
        // furthest left at the bottom, where the metric values and rules end.
        int left = displayPosition == 0 ? 50 : displayPosition == 3 ? 91 : displayPosition == 5 ? 57 : 68;
        int right = width - (displayPosition == 0 ? 166 : displayPosition == 5 ? 83 : 79);
        int top = DialLayout.topBelowTitle(title.get_y(), title.get_height(), title.get_lineSpacing()) + 8;
        int panelWidth = right - left;
        int rowPitch = 48;
        int rowTop = height - 23 - rowPitch * (METRICS.length - 1);
        int plotTop = top + 150;

        StaticImageParams params = new StaticImageParams();
        params.x = left;
        params.y = plotTop;
        params.width = panelWidth;
        params.height = height - plotTop - 20;
        params.layoutable = false;
        StaticImage chartWidget = new StaticImage();
        chartWidget.init(params, "HmiMonitor_Chart", 0);
        Chart chart = new Chart(panelWidth, Math.max(12, rowTop - plotTop - 8), rowPitch);
        chartWidget.setUI(chart);
        widgets.add(chartWidget);

        TextArea uptime = text(widgets, "UptimeValue", left, top - 4, panelWidth, 78, valueStyle, 52, 1);
        uptime.set_lineBreakMode(TextAreaModel.LINEBREAKMODE_NONE);
        uptime.set_shorten(false);
        TextArea uptimeLabel = text(widgets, "UptimeLabel", left, top + 74, panelWidth, 34, unitStyle, 28, 1);
        TextArea[] labels = new TextArea[METRICS.length];
        TextArea[] values = new TextArea[METRICS.length];
        int valueWidth = 94;
        int valueLeft = right - 30 - valueWidth;
        for (int i = 0; i < METRICS.length; i++) {
            int y = i == 0 ? top + 103 : rowTop + rowPitch * (i - 1);
            labels[i] = text(widgets, METRICS[i] + "Label", left, y, valueLeft - left - 9, 44, unitStyle, 30, 0);
            values[i] = text(widgets, METRICS[i] + "Value", valueLeft, y, valueWidth, 44, valueStyle, 31, 2);
        }
        return new Face(uptime, uptimeLabel, labels, values, chartWidget, chart);
    }

    private static TextArea text(List<AbstractWidget> widgets, String name, int x, int y, int width, int height,
                                 TextAreaModel template, int size, int alignment) {
        TextArea widget = PerformancePage.text("HmiMonitor_" + name, "", x, y, width, height, template, false);
        de.vw.mib.graphics.font.FontAttribs font = new de.vw.mib.graphics.font.FontAttribs(widget.get_font());
        font.setSize(size);
        widget.set_font(font);
        widget.set_alignmentHorizontal(alignment);
        widget.set_alignmentVertical(1);
        widget.set_baselineOffset(0);
        widgets.add(widget);
        return widget;
    }

    private static String uptime(long seconds) {
        return seconds < 0 ? UNAVAILABLE : String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600,
            seconds / 60 % 60, seconds % 60);
    }

    private static String percent(double value) {
        return Double.isFinite(value) ? Math.round(value) + "%" : UNAVAILABLE;
    }

    static final class Face {
        private final TextArea uptime, uptimeLabel;
        private final TextArea[] labels, values;
        private final StaticImage chartWidget;
        private final Chart chart;
        private HmiMonitorReadings.Snapshot rendered;
        private long languageRevision = -1;

        Face(TextArea uptime, TextArea uptimeLabel, TextArea[] labels, TextArea[] values,
             StaticImage chartWidget, Chart chart) {
            this.uptime = uptime;
            this.uptimeLabel = uptimeLabel;
            this.labels = labels;
            this.values = values;
            this.chartWidget = chartWidget;
            this.chart = chart;
        }

        void update() {
            long language = HmiLanguage.revision();
            if (languageRevision != language) {
                languageRevision = language;
                uptimeLabel.set_text(TileText.text("tile.monitor.uptime"));
                labels[0].set_text(TileText.text("tile.monitor.cpu") + " · " + TileText.format("scope.duration", HmiMonitorReadings.HISTORY_LENGTH));
                for (int i = 1; i < labels.length; i++) labels[i].set_text(TileText.text("tile.monitor." + METRICS[i]));
            }
            HmiMonitorReadings.Snapshot current = latest;
            if (current == rendered) return;
            rendered = current;
            uptime.set_text(uptime(current.uptimeSeconds));
            values[0].set_text(percent(current.cpu));
            values[1].set_text(percent(current.memory));
            values[2].set_text(percent(current.storage));
            values[3].set_text(percent(current.heap));
            chart.setHistory(current.cpuHistory);
            chartWidget.repaint();
        }

        void snapshot(Properties status, String prefix) {
            HmiMonitorReadings.Snapshot current = rendered == null ? HmiMonitorReadings.EMPTY : rendered;
            status.setProperty(prefix + "monitor.worker", Boolean.toString(workerActive()));
            status.setProperty(prefix + "monitor.uptime", Long.toString(current.uptimeSeconds));
            status.setProperty(prefix + "monitor.uptimeReadout", uptime.get_text());
            status.setProperty(prefix + "monitor.uptimeWidth", Integer.toString(uptime.get_width()));
            status.setProperty(prefix + "monitor.cpu", percent(current.cpu));
            status.setProperty(prefix + "monitor.chartLabel", labels[0].get_text());
            status.setProperty(prefix + "monitor.memory", percent(current.memory));
            status.setProperty(prefix + "monitor.storage", percent(current.storage));
            status.setProperty(prefix + "monitor.heap", percent(current.heap));
            status.setProperty(prefix + "monitor.samples", Integer.toString(current.cpuHistory.length));
        }
    }

    private static final class Chart extends AbstractWidgetUI {
        private final int width, plotHeight, rowPitch;
        private volatile List<Point2f[]> runs = Collections.emptyList();
        private PolyLineDrawable stroke;
        private RectangleDrawable divider;

        Chart(int width, int plotHeight, int rowPitch) {
            this.width = width;
            this.plotHeight = plotHeight;
            this.rowPitch = rowPitch;
        }

        void setHistory(double[] history) {
            List<Point2f[]> next = new ArrayList<>();
            List<Point2f> run = new ArrayList<>();
            for (int i = 0; i <= history.length; i++) {
                if (i == history.length || !Double.isFinite(history[i])) {
                    if (run.size() >= 2) next.add(run.toArray(new Point2f[run.size()]));
                    run.clear();
                } else {
                    int fromEnd = history.length - 1 - i;
                    float x = width - 2 - (width - 4) * fromEnd / (HmiMonitorReadings.HISTORY_LENGTH - 1f);
                    float y = (float) ((plotHeight - 4) * (1 - history[i] / 100));
                    run.add(new Point2f(x, y));
                }
            }
            runs = next;
        }

        @Override public void paint(Graphics3D graphics, ViewModel view, WidgetModel widget, Rectangle clip,
                                    Rectangle bounds, boolean debug, float alpha, int effect) {
            try {
                if (stroke == null) stroke = graphics.getDrawableManager().createPolyLineDrawable();
                if (divider == null) divider = graphics.getDrawableManager().createRectangleDrawable();
                divider.setColor(new Color4f(0xFF77797B));
                divider.setAlpha(alpha * 0.6f);
                for (int row = 0; row < METRICS.length - 1; row++) {
                    divider.set(0, plotHeight + 4 + row * rowPitch, width, 1);
                    divider.draw();
                }
                stroke.setClosed(false);
                stroke.setColor(new Color4f(ShiftLightTheme.accentColor()));
                stroke.setAlpha(alpha);
                stroke.setStrokeWidth(3);
                for (Point2f[] run : runs) {
                    stroke.setCoordinates2D(run);
                    stroke.draw();
                }
            } catch (DrawableException failure) {
                logDrawableError(failure);
            }
        }

        @Override public void deInit() {
            disposeDrawable(stroke);
            disposeDrawable(divider);
            stroke = null;
            divider = null;
            super.deInit();
        }
    }
}
