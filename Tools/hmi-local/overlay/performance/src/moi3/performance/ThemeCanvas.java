package moi3.performance;

import de.vw.mib.graphics.Color4f;
import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.GraphicsException;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.graphics.buffer.Buffer.Usage;
import de.vw.mib.graphics.drawable.DrawableException;
import de.vw.mib.graphics.effect.color.ColorEffect;
import de.vw.mib.graphics.math.Transform;
import de.vw.mib.graphics.math.algebra.Matrix4f;
import de.vw.mib.graphics.mesh.BufferMesh;
import de.vw.mib.graphics.mesh.MeshManager;
import de.vw.mib.graphics.mesh.Primitives;
import de.vw.mib.graphics.mesh.Primitives.Type;
import de.vw.mib.graphics.mesh.VertexBuffer;
import de.vw.mib.graphics.mesh.VertexBufferStreamMapping;
import de.vw.mib.graphics.mesh.VertexFormat;
import de.vw.mib.graphics.mesh.VertexFormat.VertexAttribute.DataType;
import de.vw.mib.graphics.mesh.VertexFormat.VertexAttribute.Semantic;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.ui.AbstractWidgetUI;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;

/**
 * Draws the colour layers of a ThemeScene as dynamic GPU triangle strips (one mesh per colour, cached and re-uploaded
 * only when the scene changes). The first paint error latches the canvas: it stops drawing and reports failed(), so the
 * page falls back to the standard look instead of showing a half-drawn tile.
 */
final class ThemeCanvas extends AbstractWidgetUI {
    private static final int LAYERS = ThemeScene.MAX_LAYERS;
    private final Object lock = new Object();
    private final float[][] pending = new float[LAYERS][];
    private final int[] pendingUsed = new int[LAYERS];
    private final int[] pendingColor = new int[LAYERS];
    private int pendingLayers;
    private int version;
    private final Mesh[] meshes = new Mesh[LAYERS];
    private int drawnVersion = -1;
    private int drawnLayers;
    private volatile boolean failed;

    boolean failed() {
        return failed;
    }

    /** Copies the scene when it differs from the last published one; true when something changed. */
    boolean publish(ThemeScene scene) {
        synchronized (lock) {
            int count = Math.min(LAYERS, scene.layers);
            boolean same = count == pendingLayers;
            for (int i = 0; same && i < count; i++)
                same = pendingColor[i] == scene.colors[i] && pendingUsed[i] == scene.used[i] && equal(pending[i], scene.vertices[i], scene.used[i]);
            if (same) return false;
            for (int i = 0; i < count; i++) {
                int n = scene.used[i];
                if (pending[i] == null || pending[i].length < n) pending[i] = new float[Math.max(256, n)];
                System.arraycopy(scene.vertices[i], 0, pending[i], 0, n);
                pendingUsed[i] = n;
                pendingColor[i] = scene.colors[i];
            }
            pendingLayers = count;
            version++;
            return true;
        }
    }

    private static boolean equal(float[] a, float[] b, int n) {
        if (a == null) return n == 0;
        for (int i = 0; i < n; i++) if (a[i] != b[i]) return false;
        return true;
    }

    @Override
    public void paint(Graphics3D g, ViewModel view, WidgetModel widget, Rectangle bounds, Rectangle clip, boolean enabled, float alpha, int flags) {
        if (failed) return;
        try {
            synchronized (lock) {
                if (drawnVersion != version) {
                    for (int i = 0; i < pendingLayers; i++) {
                        int vertexCount = pendingUsed[i] / 2;
                        if (meshes[i] == null || meshes[i].capacity < vertexCount) {
                            dispose(meshes[i]);
                            meshes[i] = null;
                            meshes[i] = new Mesh(g.getMeshManager(), Math.max(64, (vertexCount + 127) / 128 * 128));
                        }
                        meshes[i].upload(pending[i], pendingUsed[i], pendingColor[i]);
                    }
                    drawnLayers = pendingLayers;
                    drawnVersion = version;
                }
            }
            for (int i = 0; i < drawnLayers; i++) meshes[i].draw(g, alpha);
        } catch (GraphicsException error) {
            latch();
            try {
                logDrawableError(new DrawableException(error));
            } catch (RuntimeException | LinkageError | OutOfMemoryError logging) {
                // Logging must not throw out of paint either.
            }
        } catch (RuntimeException | LinkageError | OutOfMemoryError error) {
            // The framework paints without a safety net: nothing, an out of memory error included, may leave this method.
            latch();
            try {
                TileFailures.once("canvas paint", "tile theme canvas disabled after a paint error", error);
            } catch (RuntimeException | LinkageError | OutOfMemoryError logging) {
                // The failure is already latched; a second error while logging it is dropped.
            }
        }
    }

    private void latch() {
        failed = true;
        drawnLayers = 0;
    }

    private static void dispose(Mesh mesh) {
        if (mesh != null) mesh.mesh.dispose();
    }

    @Override
    public void deInit() {
        synchronized (lock) {
            for (int i = 0; i < LAYERS; i++) {
                dispose(meshes[i]);
                meshes[i] = null;
            }
            drawnVersion = -1;
            drawnLayers = 0;
        }
        super.deInit();
    }

    /** One colour layer: a dynamic 2D triangle strip drawn with the colour effect, without allocations while painting. */
    static final class Mesh {
        final BufferMesh mesh;
        final VertexBuffer buffer;
        final Primitives strip;
        final ByteBuffer coordinates;
        final int capacity;
        final Transform view = new Transform();
        final Matrix4f projection = new Matrix4f();
        final Matrix4f combined = new Matrix4f();
        final Color4f tint = new Color4f(0);
        Color4f color = new Color4f(0);
        int count;

        Mesh(MeshManager manager, int capacity) throws GraphicsException {
            VertexFormat format = new VertexFormat();
            format.addVertexAttribute(DataType.FLOAT, 2, false, Semantic.POSITION);
            this.capacity = capacity;
            coordinates = ByteBuffer.allocateDirect(capacity * format.getVertexSize()).order(ByteOrder.nativeOrder());
            strip = new Primitives(Type.TRIANGLE_STRIP, 0, capacity - 1);
            buffer = manager.createVertexBuffer(capacity, format, Usage.DYNAMIC);
            try {
                mesh = manager.createMesh(Collections.singletonList(strip), capacity, Collections.singletonList(buffer), new VertexBufferStreamMapping(buffer));
            } catch (GraphicsException error) {
                buffer.dispose();
                throw error;
            }
        }

        void upload(float[] vertices, int used, int argb) {
            ((Buffer) coordinates).clear();
            for (int i = 0; i < used; i++) coordinates.putFloat(vertices[i]);
            ((Buffer) coordinates).flip();
            buffer.setContent(0, coordinates);
            count = used / 2;
            if (count > 0) strip.setMaxVertex(count - 1);
            color = new Color4f(argb);
        }

        void draw(Graphics3D g, float alpha) throws GraphicsException {
            if (count < 3) return;
            g.getViewTransformation(view);
            Matrix4f modelView = view.getAsMatrix();
            g.getProjectionTransformation(projection);
            ColorEffect effect = g.getEffectManager().getColorEffect();
            effect.setModelViewMatrix(modelView);
            if (effect.isModelViewProjectionMatrixRequired()) {
                projection.mul(modelView, combined);
                effect.setModelViewProjectionMatrix(combined);
            } else {
                effect.setProjectionMatrix(projection);
            }
            color.modulateAlpha(alpha, tint);
            effect.setColor(tint);
            effect.bind();
            BufferMesh previous = g.getMesh();
            boolean culling = g.isCullingEnabled();
            g.setCullingEnabled(false);
            try {
                g.setMesh(mesh);
                g.draw(strip);
            } finally {
                g.setMesh(previous);
                g.setCullingEnabled(culling);
            }
        }
    }
}
