package moi3.performance;

import de.vw.mib.graphics.Color4f;
import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.graphics.drawable.DrawableException;
import de.vw.mib.graphics.drawable.shape.PolyLineDrawable;
import de.vw.mib.graphics.drawable.shape.RectangleDrawable;
import de.vw.mib.graphics.Color;
import de.vw.mib.graphics.font.FontAttribs;
import de.vw.mib.graphics.image.Image;
import de.vw.mib.graphics.math.geometry.Point2f;
import de.vw.mib.widgets.Button;
import de.vw.mib.widgets.controller.DefaultPushButtonController;
import de.vw.mib.widgets.event.OutEventAdapter;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.params.ButtonParams;
import de.vw.mib.widgets.ui.ButtonUI;
import de.vw.mib.widgets.ui.AbstractWidgetUI;
import de.vw.mib.widgets.AbstractWidget;
import de.vw.mib.widgets.StaticImage;
import de.vw.mib.widgets.TextArea;
import de.vw.mib.widgets.models.StaticImageModel;
import de.vw.mib.widgets.models.TextAreaModel;
import de.vw.mib.widgets.params.StaticImageParams;
import de.vw.mib.widgets.ui.StaticImageUI;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntSupplier;
import moi3.i18n.HmiLanguage;

/** Image presentation plus the shared worker for painted tiles and the photo settings list. */
final class PictureFramePage {
    static final String IMAGE_PREFIX = "moi3-usb-photo:";
    private static final int[] DISPLAY_SHAPE = {0, 1, 2, 2, 1, 3};
    private static final AtomicLong NEXT_IMAGE = new AtomicLong();
    private static final ScheduledThreadPoolExecutor WORKER = new ScheduledThreadPoolExecutor(1, work -> {
        Thread thread = new Thread(work, "moi3-picture-frame");
        thread.setDaemon(true);
        return thread;
    });
    private static final Frame EMPTY = new Frame("", null, null, null);
    private static volatile boolean paused;
    private static volatile int latestCount;
    private static UsbPictureSource.Photo lastPhoto;
    private static long timerRevision;
    private static volatile Slides slides = new Slides(EMPTY, null, null);
    private static Silhouette[] silhouettes;
    private static Session session;
    private static ScheduledFuture<?> polling;

    static {
        WORKER.setRemoveOnCancelPolicy(true);
    }

    private PictureFramePage() { }

    static synchronized void visible(boolean visible) {
        if (!visible) {
            if (session != null) {
                polling.cancel(false);
                polling = null;
                session = null;
                slides = new Slides(EMPTY, null, null);
                latestCount = 0;
            }
            return;
        }
        if (session == null) {
            Path root = Boolean.getBoolean("moi3.oncar") ? Paths.get("/") :
                Paths.get(System.getProperty("moi3.local.root", ""), "tmp", "moi3-picture-frame");
            paused = !TileThemeSettings.pausedPicture().isEmpty();
            Session active = new Session(root, lastPhoto);
            session = active;
            polling = WORKER.scheduleWithFixedDelay(active::poll, 0, 1, TimeUnit.SECONDS);
        }
    }

    static synchronized void step(int direction) {
        if (session == null || slides.current.photo == null || direction == 0) return;
        Frame ready = direction < 0 ? slides.previous : slides.next;
        if (session.steps == 0 && ready != null) {
            slides = slides.centerOn(ready);
            session.manualSelection = true;
        } else {
            session.steps = Math.max(-latestCount, Math.min(latestCount, session.steps + direction));
        }
        session.navigation++;
        session.wake();
    }

    static synchronized void togglePlayback() {
        if (session == null || slides.current.photo == null && !paused) return;
        TileThemeSettings.setPausedPicture(paused ? "" : slides.current.photo.id);
        paused = !paused;
        timerRevision++;
        session.wake();
    }

    static UsbPictureSource.Bitmap image(String uri) {
        Slides published = slides;
        UsbPictureSource.Bitmap bitmap = published.current.image(uri);
        if (bitmap == null && published.previous != null) bitmap = published.previous.image(uri);
        if (bitmap == null && published.next != null) bitmap = published.next.image(uri);
        return bitmap;
    }

    static String photoUri(int offset, int shape) {
        Frame frame = slides.at(offset);
        return frame.uri == null ? null : frame.uri + "-" + shape;
    }

    static Face add(List<AbstractWidget> widgets, int width, int height, int displayPosition,
                    StaticImageModel backdrop, TextAreaModel title, TextAreaModel unitStyle, Image[] nativeButtonBackgrounds) {
        StaticImageParams params = new StaticImageParams();
        params.x = backdrop.get_x();
        params.y = backdrop.get_y();
        params.width = backdrop.get_width();
        params.height = backdrop.get_height();
        params.layoutable = false;
        params.visible = false;
        params.image = new Image();
        StaticImage picture = new StaticImage();
        picture.init(params, "PictureFrame_Photo", 0);
        picture.setUI(new StaticImageUI());

        // Keep unavailable messages within the readable area of every factory silhouette.
        int left = displayPosition == 0 ? 64 : displayPosition == 5 ? 74 : 91;
        int right = width - (displayPosition == 0 ? 160 : 120);
        int top = DialLayout.topBelowTitle(title.get_y(), title.get_height(), title.get_lineSpacing()) + 17;
        int statusHeight = height - top - 27;
        TextArea status = PerformancePage.text("PictureFrame_Status", "", left, top + (statusHeight - 80) / 2,
            right - left, 80, unitStyle, false);
        status.set_alignmentHorizontal(1);
        status.set_alignmentVertical(1);
        status.set_baselineOffset(0);
        widgets.add(status);
        // Button_FPA_Tile_Next in the supplier Drive Profile tile uses a
        // 115 × 97 button, a state-driven background and an inset 80px icon.
        StaticImageParams buttonSurface = new StaticImageParams();
        buttonSurface.width = 115;
        buttonSurface.height = 97;
        buttonSurface.layoutable = false;
        StaticImage surface = new StaticImage();
        surface.init(buttonSurface, "PictureFrame_Playback_Background", 0);
        surface.setUI(new StaticImageUI());

        StaticImageParams iconParams = new StaticImageParams();
        iconParams.width = iconParams.height = 80;
        iconParams.x = 18;
        iconParams.y = 8;
        iconParams.layoutable = false;
        StaticImage icon = new StaticImage();
        icon.init(iconParams, "PictureFrame_Playback_Icon", 0);
        icon.setUI(new PlaybackIcon());

        ButtonParams control = new ButtonParams();
        control.x = right - 95;
        control.y = 12;
        control.width = 115;
        control.height = 97;
        control.layoutable = false;
        control.visible = false;
        control.interactive = true;
        control.activated = true;
        control.eventSender = "PictureFrame_Playback";
        control.imagesBackground = nativeButtonBackgrounds;
        control.imageBackgroundRef = surface;
        Button playback = new Button();
        playback.init(control, "PictureFrame_Playback", 0);
        playback.setUI(new ButtonUI());
        playback.setController(new DefaultPushButtonController());
        playback.setChildren(new WidgetModel[]{surface, icon});
        playback.getController().addOutEventListener(new OutEventAdapter() {
            @Override public void outHMIEventFired(String event) {
                if ("released".equals(event) && playback.is_visible()) {
                    togglePlayback();
                    icon.repaint();
                }
            }
        });
        widgets.add(playback);
        return new Face(picture, status, playback, DISPLAY_SHAPE[displayPosition]);
    }

    static final class Face {
        private final StaticImage picture;
        private final TextArea status;
        private final Button playback;
        private boolean proximity;
        private IntSupplier offset = () -> 0;
        private final int shape;
        private String renderedUri;
        private String renderedStatus = "";
        private String renderedFilename = "";
        private long languageRevision = -1;

        Face(StaticImage picture, TextArea status, Button playback, int shape) {
            this.picture = picture;
            this.status = status;
            this.playback = playback;
            this.shape = shape;
        }

        StaticImage background() { return picture; }

        private int look;
        private Color baseColor;
        private FontAttribs baseFont;

        /**
         * Chrome only: the photo is the content, so the theme changes just the empty-state and status message (a larger,
         * brighter line; Ring centred as the standard, Bars slightly smaller). Standard restores the remembered style.
         */
        private void chrome() {
            int next = TileTheme.chrome(PerformancePage.PICTURE_FRAME);
            if (next == look) return;
            try {
                if (look == 0) {
                    baseColor = status.get_colorForeground();
                    baseFont = status.get_font();
                }
                if (next == 0) {
                    status.set_colorForeground(baseColor);
                    status.set_font(baseFont);
                } else {
                    status.set_colorForeground(new Color(ThemePalette.TEXT));
                    status.set_font(new FontAttribs(ThemeScene.FONT, next == TileThemeSettings.THEME_RING ? 34 : 30, 0));
                }
                look = next;
            } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
                TileTheme.chromeFailed(PerformancePage.PICTURE_FRAME, failure);
                look = 0;
                try {
                    if (baseColor != null) status.set_colorForeground(baseColor);
                    if (baseFont != null) status.set_font(baseFont);
                } catch (RuntimeException | LinkageError | OutOfMemoryError restoreFailure) {
                    TileFailures.once("picture frame restore", "tile theme could not restore the picture frame status style", restoreFailure);
                }
            }
        }

        void previewOffset(IntSupplier offset) { this.offset = offset; }

        void proximity(boolean near) {
            proximity = near;
            playback.set_visible(near && offset.getAsInt() == 0 && (renderedUri != null || paused));
        }

        void update() {
            chrome();
            int position = offset.getAsInt();
            Frame frame = slides.at(position);
            long language = HmiLanguage.revision();
            String nextUri = frame.uri == null ? null : frame.uri + "-" + shape;
            if (!Objects.equals(nextUri, renderedUri)) {
                Image image = nextUri == null ? null : TileIcons.pictureBackground(nextUri);
                renderedUri = image == null ? null : nextUri;
                renderedFilename = image == null ? "" : frame.photo.filename;
                picture.set_image(image == null ? new Image() : image);
                picture.set_visible(image != null);
                picture.repaint();

            }
            playback.set_visible(proximity && position == 0 && (renderedUri != null || paused));
            String key = nextUri != null && renderedUri == null ? "unavailable" : frame.status;
            if (!renderedStatus.equals(key) || languageRevision != language) {
                renderedStatus = key;
                languageRevision = language;
                status.set_text(key.isEmpty() ? "" : TileText.text("tile.picture." + key));
            }
        }

        void snapshot(Properties status, String prefix) {
            status.setProperty(prefix + "picture.state", renderedUri == null ? renderedStatus : "image");
            status.setProperty(prefix + "picture.photo", renderedFilename);
            status.setProperty(prefix + "picture.count", Integer.toString(latestCount));
            status.setProperty(prefix + "picture.paused", Boolean.toString(paused));
            status.setProperty(prefix + "picture.controlVisible", Boolean.toString(playback.is_visible()));
            status.setProperty(prefix + "picture.controlX", Integer.toString(playback.getAbsX() + playback.get_width() / 2));
            status.setProperty(prefix + "picture.controlY", Integer.toString(playback.getAbsY() + playback.get_height() / 2));
            status.setProperty(prefix + "picture.worker", Boolean.toString(workerActive()));
            status.setProperty(prefix + "picture.visible", Boolean.toString(picture.is_visible()));
            status.setProperty(prefix + "picture.x", Integer.toString(picture.get_x()));
            status.setProperty(prefix + "picture.y", Integer.toString(picture.get_y()));
            status.setProperty(prefix + "picture.width", Integer.toString(picture.get_width()));
            status.setProperty(prefix + "picture.height", Integer.toString(picture.get_height()));
        }
    }

    private static synchronized boolean workerActive() {
        return session != null;
    }

    private static final class PlaybackIcon extends AbstractWidgetUI {
        private RectangleDrawable bar;
        private PolyLineDrawable triangle;

        @Override public void paint(Graphics3D graphics, ViewModel view, WidgetModel widget, Rectangle clip,
                                    Rectangle bounds, boolean debug, float alpha, int effect) {
            try {
                if (bar == null) bar = graphics.getDrawableManager().createRectangleDrawable();
                if (triangle == null) triangle = graphics.getDrawableManager().createPolyLineDrawable();
                if (paused) {
                    triangle.setClosed(true);
                    triangle.setCoordinates2D(new Point2f[]{new Point2f(31, 26), new Point2f(52, 40), new Point2f(31, 54)});
                    triangle.setStrokeWidth(4);
                    triangle.setColor(new Color4f(0xFFFFFFFF));
                    triangle.setAlpha(alpha);
                    triangle.draw();
                } else {
                    bar.setColor(new Color4f(0xFFFFFFFF));
                    bar.setAlpha(alpha);
                    bar.set(28, 27, 8, 26);
                    bar.draw();
                    bar.set(44, 27, 8, 26);
                    bar.draw();
                }
            } catch (DrawableException failure) {
                logDrawableError(failure);
            }
        }

        @Override public void deInit() {
            disposeDrawable(bar);
            disposeDrawable(triangle);
            bar = null;
            triangle = null;
            super.deInit();
        }
    }

    /** Current photo and at most one prepared native background in either direction. */
    private static final class Slides {
        final Frame current, previous, next;

        Slides(Frame current, Frame previous, Frame next) {
            this.current = current;
            this.previous = previous;
            this.next = next;
        }

        Frame at(int offset) {
            Frame adjacent = offset < 0 ? previous : offset > 0 ? next : null;
            return adjacent == null ? current : adjacent;
        }

        Frame find(UsbPictureSource.Photo photo) {
            if (photo.equals(current.photo)) return current;
            if (previous != null && photo.equals(previous.photo)) return previous;
            if (next != null && photo.equals(next.photo)) return next;
            return null;
        }

        Slides centerOn(Frame frame) {
            if (frame == current) return this;
            return new Slides(frame, frame == next ? current : null, frame == previous ? current : null);
        }
    }

    private static final class Frame {
        final String status, uri;
        final UsbPictureSource.Photo photo;
        final UsbPictureSource.Bitmap[] covered;

        Frame(String status, String uri, UsbPictureSource.Photo photo, UsbPictureSource.Bitmap[] covered) {
            this.status = status;
            this.uri = uri;
            this.photo = photo;
            this.covered = covered;
        }

        UsbPictureSource.Bitmap image(String key) {
            if (covered == null) return null;
            for (int shape = 0; shape < covered.length; shape++) {
                if (key.equals(uri + "-" + shape)) return covered[shape];
            }
            return null;
        }

        static Frame message(String status, Frame previous) {
            return previous.covered == null && status.equals(previous.status) ? previous : new Frame(status, null, null, null);
        }
    }

    private static final class Silhouette {
        final int width, height;
        final byte[] alpha;

        Silhouette(PngRgba image) {
            width = image.width;
            height = image.height;
            alpha = new byte[width * height];
            for (int pixel = 0; pixel < alpha.length; pixel++) alpha[pixel] = image.pixels[pixel * 4 + 3];
        }
    }

    private static UsbPictureSource.Bitmap[] cover(UsbPictureSource.Bitmap bitmap) throws IOException {
        if (silhouettes == null) {
            Silhouette[] loaded = new Silhouette[4];
            // These packaged black backgrounds retain the exact factory edge alpha in every slot role.
            for (int shape = 0; shape < loaded.length; shape++) {
                try (InputStream input = PictureFramePage.class.getResourceAsStream("backgrounds/black-" + shape + ".png")) {
                    if (input == null) throw new IOException("Factory tile silhouette is unavailable");
                    loaded[shape] = new Silhouette(PngRgba.read(input));
                }
            }
            silhouettes = loaded;
        }
        UsbPictureSource.Bitmap[] result = new UsbPictureSource.Bitmap[silhouettes.length];
        for (int shape = 0; shape < result.length; shape++) {
            Silhouette mask = silhouettes[shape];
            result[shape] = UsbPictureSource.cover(bitmap, mask.width, mask.height, mask.alpha);
        }
        return result;
    }

    private static final class Session {
        final Path root;
        final Set<UsbPictureSource.Photo> failed = new HashSet<>();
        final UsbPictureSource.Photo resumePhoto;
        private Frame frame = EMPTY;
        private long shownAt, observedTimer;
        private int steps;
        private long navigation;
        private boolean manualSelection;
        private boolean scheduled, starting = true;

        Session(Path root, UsbPictureSource.Photo resumePhoto) {
            this.root = root;
            this.resumePhoto = resumePhoto;
        }

        void wake() {
            if (scheduled) return;
            scheduled = true;
            WORKER.execute(() -> {
                synchronized (PictureFramePage.class) { scheduled = false; }
                poll();
            });
        }

        void poll() {
            int move;
            String held;
            long timer, navigationAtStart;
            Slides start;
            boolean manuallySelected;
            synchronized (PictureFramePage.class) {
                if (session != this) return;
                move = steps;
                held = TileThemeSettings.pausedPicture();
                timer = timerRevision;
                start = slides;
                manuallySelected = manualSelection;
                navigationAtStart = navigation;
            }
            frame = start.current;
            UsbPictureSource.Listing listing = UsbPictureSource.scan(root);
            failed.retainAll(listing.photos);
            long now = System.nanoTime();
            if (timer != observedTimer) {
                observedTimer = timer;
                shownAt = now;
            }
            if (manuallySelected) shownAt = now;
            String selected = manuallySelected && !held.isEmpty() ? frame.photo.id : held;
            update(listing, start, move, selected, now);
            Slides shown;
            synchronized (PictureFramePage.class) {
                if (session != this || navigation != navigationAtStart) return;
                if ((manuallySelected || move != 0) && !held.isEmpty() && frame.photo != null && held.equals(TileThemeSettings.pausedPicture()))
                    TileThemeSettings.setPausedPicture(frame.photo.id);
                steps = 0;
                manualSelection = false;
                paused = !TileThemeSettings.pausedPicture().isEmpty();
                latestCount = listing.photos.size();
                lastPhoto = frame.photo;
                shown = start.centerOn(frame);
                slides = shown;
            }
            if (frame.photo == null || listing.photos.size() < 2) return;
            Frame previous = neighbor(listing.photos, start, shown, -1, null);
            Frame next = neighbor(listing.photos, start, shown, 1, previous);
            synchronized (PictureFramePage.class) {
                if (session == this && navigation == navigationAtStart)
                    slides = new Slides(frame, previous, next);
            }
        }

        private Frame neighbor(List<UsbPictureSource.Photo> entries, Slides before, Slides shown,
                               int direction, Frame other) {
            int current = entries.indexOf(shown.current.photo);
            for (int offset = 1; offset < entries.size(); offset++) {
                UsbPictureSource.Photo photo = entries.get(Math.floorMod(current + offset * direction, entries.size()));
                if (failed.contains(photo)) continue;
                if (other != null && photo.equals(other.photo)) return other;
                Frame cached = before.find(photo);
                if (cached != null) return cached;
                try {
                    return decode(photo);
                } catch (IOException | RuntimeException | LinkageError unavailable) {
                    failed.add(photo);
                }
            }
            return null;
        }

        private static Frame decode(UsbPictureSource.Photo photo) throws IOException {
            UsbPictureSource.Bitmap[] variants = cover(UsbPictureSource.decode(photo));
            return new Frame("", IMAGE_PREFIX + NEXT_IMAGE.incrementAndGet(), photo, variants);
        }

        private void update(UsbPictureSource.Listing listing, Slides start, int move, String held, long now) {
            if (!listing.mounted || listing.photos.isEmpty()) {
                frame = Frame.message(listing.mounted ? "empty" : "noUsb", frame);
                starting = false;
                return;
            }
            List<UsbPictureSource.Photo> entries = listing.photos;
            int heldIndex = -1;
            if (!held.isEmpty() && move == 0) {
                for (int i = 0; i < entries.size(); i++) {
                    if (entries.get(i).id.equals(held)) { heldIndex = i; break; }
                }
                if (heldIndex < 0 || failed.contains(entries.get(heldIndex))) {
                    frame = Frame.message("unavailable", frame);
                    return;
                }
            }
            int current = frame.photo == null ? -1 : entries.indexOf(frame.photo);
            if (current < 0 && frame.covered != null) frame = EMPTY;
            long duration = TimeUnit.SECONDS.toNanos(TileThemeSettings.pictureSeconds());
            if (move == 0 && current >= 0 && (heldIndex == current || heldIndex < 0 && now - shownAt < duration)) return;

            int direction = move < 0 ? -1 : 1;
            int resume = heldIndex >= 0 ? heldIndex : starting && resumePhoto != null ? entries.indexOf(resumePhoto) : -1;
            starting = false;
            int index = resume >= 0 ? resume : current < 0 && direction < 0 ? 0 : current;
            int available = entries.size() - failed.size();
            int remaining = 1;
            if (resume >= 0) remaining = 0;
            else if (move != 0 && available > 0) remaining = Math.floorMod(Math.abs(move) - 1, available) + 1;
            for (int attempt = 0; attempt < entries.size(); attempt++) {
                if (remaining > 0) index = Math.floorMod(index + direction, entries.size());
                UsbPictureSource.Photo photo = entries.get(index);
                if (failed.contains(photo)) { remaining = Math.max(1, remaining); continue; }
                if (remaining > 1) { remaining--; continue; }
                if (photo.equals(frame.photo)) { shownAt = now; return; }
                try {
                    Frame cached = start.find(photo);
                    frame = cached == null ? decode(photo) : cached;
                    shownAt = System.nanoTime();
                    return;
                } catch (IOException | RuntimeException | LinkageError unavailable) {
                    failed.add(photo);
                    if (heldIndex >= 0) { frame = Frame.message("unavailable", frame); return; }
                    remaining = 1;
                    if (!Boolean.getBoolean("moi3.oncar"))
                        System.err.println("[PICTURE FRAME] Decode unavailable: " + unavailable);
                }
            }
            if (frame.covered == null) frame = Frame.message("unavailable", frame);
        }
    }
}
