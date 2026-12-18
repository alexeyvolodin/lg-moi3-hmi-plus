package moi3.performance;

import de.vw.mib.graphics.Color;
import de.vw.mib.graphics.Color4f;
import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.graphics.GraphicsException;
import de.vw.mib.graphics.buffer.Buffer;
import de.vw.mib.graphics.drawable.Drawable;
import de.vw.mib.graphics.drawable.DrawableException;
import de.vw.mib.graphics.drawable.image.ScaleImageDrawable;
import de.vw.mib.graphics.drawable.offscreen.OffscreenDrawable;
import de.vw.mib.graphics.drawable.shape.EllipseDrawable;
import de.vw.mib.graphics.drawable.shape.PolyLineDrawable;
import de.vw.mib.graphics.effect.color.ColorEffect;
import de.vw.mib.graphics.image.Image;
import de.vw.mib.graphics.math.Transform;
import de.vw.mib.graphics.math.Util;
import de.vw.mib.graphics.math.algebra.Matrix4f;
import de.vw.mib.graphics.math.geometry.Point2f;
import de.vw.mib.widgets.models.AbstractInstrumentsModel;
import de.vw.mib.widgets.models.InstrumentsModel;
import de.vw.mib.widgets.ui.AbstractInstrumentsUI;
import de.vw.mib.widgets.ui.AbstractWidgetUI;
import de.vw.mib.widgets.ui.ImageLoadingException;
import de.vw.mib.graphics.mesh.BufferMesh;
import de.vw.mib.graphics.mesh.MeshManager;
import de.vw.mib.graphics.mesh.Primitives;
import de.vw.mib.graphics.mesh.VertexBuffer;
import de.vw.mib.graphics.mesh.VertexBufferStreamMapping;
import de.vw.mib.graphics.mesh.VertexFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.List;

/**
 * Draws {@link VectorDial} shapes over optional face artwork. The static scale is rendered once into an
 * offscreen texture. The moving pointer or fill arc follows the widget's internal angle.
 * The G-meter uses the halo positions like the factory G-meter UI.
 */
public final class VectorInstrumentsUI extends AbstractInstrumentsUI {
    private final String gauge;
    private VectorDial dial;
    private long builtRevision=-1;
    private int builtSize=-1;
    private int builtIndicatorColor;
    private PolyLineDrawable line;
    private EllipseDrawable ellipse;
    private OffscreenDrawable faceLayer;
    private DialFace artworkFace;
    private Image artworkImage;
    private ScaleImageDrawable artworkDrawable;
    private DialFace builtFace;
    private boolean builtFaceOnly;
    private boolean faceDirty=true;
    private FillArcMesh discMesh;
    private double minimum=Double.NaN,maximum=Double.NaN;
    private List<VectorDial.Shape> extrema;
    public boolean setExtrema(double low,double high){
        if(Double.doubleToLongBits(low)==Double.doubleToLongBits(minimum)&&Double.doubleToLongBits(high)==Double.doubleToLongBits(maximum))return false;
        minimum=low;maximum=high;extrema=null;return true;
    }

    /** Written by the page thread that applies the theme, read by the paint thread. */
    private volatile boolean faceOnly;
    /**
     * Face-only mode (Ring theme on a dial face): only the face (art or vector fill) and its marks are drawn; no min/max marks,
     * no needle or cap. Returns whether the mode changed; the next paint rebuilds the geometry.
     */
    public boolean setFaceOnly(boolean on){
        if(on==faceOnly)return false;
        faceOnly=on;builtRevision=-1;faceDirty=true;return true;
    }
    /** Used by the tests. */
    boolean isFaceOnly(){return faceOnly;}

    public VectorInstrumentsUI(String gauge){this.gauge=gauge;}

    public void deInit(){
        disposeDrawable((Drawable)line);line=null;
        disposeDrawable((Drawable)ellipse);ellipse=null;
        disposeDrawable((Drawable)faceLayer);faceLayer=null;
        disposeDrawable(artworkDrawable);artworkDrawable=null;artworkFace=null;artworkImage=null;
        if(discMesh!=null){discMesh.mesh.dispose();discMesh=null;}
        dial=null;extrema=null;builtSize=-1;faceDirty=true;
        super.deInit();
    }

    /** Next paint rebuilds the geometry (theme or option change). */
    public void invalidateStyle(){builtRevision=-1;}

    protected void paintScale(Graphics3D g,AbstractInstrumentsModel widget){}
    protected boolean checkIfScaleParamsAreComplete(AbstractInstrumentsModel instruments){return true;}

    protected void paintSpecialContent(Graphics3D g,AbstractInstrumentsModel model,float alpha){
        int width=origBounds.width,height=origBounds.height,size=Math.min(width,height);
        if(size<=0)return;
        final boolean faceOnly=this.faceOnly;   // one read per paint: the geometry and the layers drawn agree on the mode
        long revision=DialStyles.revision();
        int indicatorColor=DialStyles.indicatorColor(TileThemeSettings.needle());
        DialFace selected=TileThemeSettings.dialFace();
        DialFace face=paintArtwork(g,model,size,alpha)?artworkFace:selected.vectorFill()?selected:DialFace.BLANK;
        if(dial==null||size!=builtSize||revision!=builtRevision||indicatorColor!=builtIndicatorColor||face!=builtFace||faceOnly!=builtFaceOnly){
            dial=DialStyles.dial(gauge,size,face);builtSize=size;builtRevision=revision;faceDirty=true;extrema=null;
            builtIndicatorColor=indicatorColor;
            builtFace=face;
            builtFaceOnly=faceOnly;
            if(dial==null)return;
        }
        float cx=width/2f,cy=height/2f;
        try{
            paintFace(g,width,height,cx,cy,alpha);
            if(faceOnly)return;
            if(TileThemeSettings.showMinMax()&&model.get_pointerIdx()==0){
                if(extrema==null)extrema=dial.extrema(minimum,maximum);
                drawShapes(g,extrema,cx,cy,alpha);
            }
            if(VectorDial.classOf(gauge).equals("gmeter"))paintGMeter(g,(InstrumentsModel)model,cx,cy,alpha);
            else paintPointer(g,model,cx,cy,alpha);
            drawShapes(g,dial.foreground,cx,cy,alpha);
        }catch(DrawableException failure){logDrawableError(failure);}
    }

    private boolean paintArtwork(Graphics3D g,AbstractInstrumentsModel model,int size,float alpha){
        DialFace face=TileThemeSettings.dialFace();
        if(face!=artworkFace){
            disposeDrawable(artworkDrawable);
            artworkDrawable=null;
            artworkImage=TileIcons.dialFace(face);
            artworkFace=face;
        }
        if(artworkImage==null)return false;
        try{
            artworkDrawable=updateScaleImageDrawable(g,model,artworkDrawable,"Dial face",artworkImage,size,size);
            if(artworkDrawable==null)return false;
            artworkDrawable.setColor(Color.WHITE.getCurrentColor());
            artworkDrawable.setAlpha(alpha);
            artworkDrawable.draw((origBounds.width-size)/2f,(origBounds.height-size)/2f);
            return true;
        }catch(DrawableException|ImageLoadingException failure){
            logDrawableError(new DrawableException(failure));
            disposeDrawable(artworkDrawable);
            artworkDrawable=null;
            artworkImage=null;
            return false;
        }
    }

    private void paintFace(Graphics3D g,int width,int height,float cx,float cy,float alpha)throws DrawableException {
        if(faceDirty||faceLayer==null||!faceLayer.isValid()||faceLayer.getSourceWidth()!=width||faceLayer.getSourceHeight()!=height){
            faceDirty=true;
            disposeDrawable((Drawable)faceLayer);faceLayer=null;
            faceLayer=AbstractWidgetUI.OffscreenDrawableHelper.createOffscreenDrawable(g,"VectorFace",width,height,false);
            cacheLayer(g,faceLayer,dial.face,cx,cy);
            faceDirty=false;
        }
        if(builtFace!=null&&builtFace.vectorFill()){
            VectorDial.Shape shape=dial.face.get(0);
            try{
                if(discMesh==null)discMesh=new FillArcMesh(g.getMeshManager());
                discMesh.upload(new VectorDial.FillArc(flatDisc(shape.width),shape.argb),0f);
                discMesh.draw(g,cx,cy,alpha);
            }catch(GraphicsException failure){throw new DrawableException(failure);}
        }
        faceLayer.setAlpha(alpha);
        faceLayer.draw();
    }

    private void cacheLayer(Graphics3D g,OffscreenDrawable layer,List<VectorDial.Shape> shapes,float cx,float cy)throws DrawableException {
        AbstractWidgetUI.OffscreenDrawableHelper.prepare(g,layer,origBounds);
        try{drawShapes(g,shapes,cx,cy,1f);}
        finally{AbstractWidgetUI.OffscreenDrawableHelper.restore(g,layer,origBounds);}
    }

    private void paintPointer(Graphics3D g,AbstractInstrumentsModel model,float cx,float cy,float alpha)throws DrawableException {
        if(model.get_pointerIdx()!=0)return;
        if(dial.pointer.isEmpty())return;
        g.pushMatrix(Graphics3D.Matrix.VIEW);
        try{
            g.translateMatrix(Graphics3D.Matrix.VIEW,cx,cy,0f);
            g.rotateMatrix(Graphics3D.Matrix.VIEW,model.getInternalAngle(),0f,0f,1f);
            drawShapes(g,dial.pointer,0f,0f,alpha);
        }finally{g.popMatrix(Graphics3D.Matrix.VIEW);}
    }

    /** Filled triangle strip, drawn with the same colour effect as the other native dial shapes. */
    static final class FillArcMesh {
        final BufferMesh mesh;
        final VertexBuffer buffer;
        final Primitives strip;
        final ByteBuffer coordinates;
        final Transform view=new Transform();
        final Matrix4f projection=new Matrix4f(),combined=new Matrix4f();
        final Color4f tint=new Color4f(0);
        float angle=Float.NaN;
        int argb;

        FillArcMesh(MeshManager manager)throws GraphicsException {
            this(manager,VectorDial.MAX_FILL_VERTICES);
        }

        FillArcMesh(MeshManager manager,int capacity)throws GraphicsException {
            VertexFormat format=new VertexFormat();
            format.addVertexAttribute(VertexFormat.VertexAttribute.DataType.FLOAT,2,false,
                                      VertexFormat.VertexAttribute.Semantic.POSITION);
            coordinates=ByteBuffer.allocateDirect(capacity*format.getVertexSize()).order(ByteOrder.nativeOrder());
            strip=new Primitives(Primitives.Type.TRIANGLE_STRIP,0,capacity-1);
            buffer=manager.createVertexBuffer(capacity,format,Buffer.Usage.DYNAMIC);
            try{
                mesh=manager.createMesh(Collections.singletonList(strip),capacity,
                                        Collections.singletonList(buffer),new VertexBufferStreamMapping(buffer));
            }catch(GraphicsException failure){
                buffer.dispose();
                throw failure;
            }
        }

        void upload(VectorDial.FillArc arc,float nextAngle){
            coordinates.clear();
            for(float coordinate:arc.vertices)coordinates.putFloat(coordinate);
            coordinates.flip();
            buffer.setContent(0,coordinates);
            strip.setMaxVertex(arc.vertices.length/2-1);
            argb=arc.argb;
            angle=nextAngle;
        }

        void draw(Graphics3D g,float cx,float cy,float alpha)throws GraphicsException {
            g.getViewTransformation(view);
            view.translate(cx,cy,0);
            Matrix4f modelView=view.getAsMatrix();
            g.getProjectionTransformation(projection);
            ColorEffect effect=g.getEffectManager().getColorEffect();
            effect.setModelViewMatrix(modelView);
            if(effect.isModelViewProjectionMatrixRequired()){
                projection.mul(modelView,combined);
                effect.setModelViewProjectionMatrix(combined);
            }else effect.setProjectionMatrix(projection);
            new Color4f(argb).modulateAlpha(alpha,tint);
            effect.setColor(tint);
            effect.bind();

            BufferMesh previous=g.getMesh();
            boolean culling=g.isCullingEnabled();
            g.setCullingEnabled(false);
            try{
                g.setMesh(mesh);
                g.draw(strip);
            }finally{
                g.setMesh(previous);
                g.setCullingEnabled(culling);
            }
        }
    }

    /** Same loop as the factory G-meter: oldest halo first, rotated to the position angle. */
    private void paintGMeter(Graphics3D g,InstrumentsModel model,float cx,float cy,float alpha)throws DrawableException {
        if(model.get_mode()!=1)return;
        int[] alphas=model.getHaloAlphasInternal();Point2f[] positions=model.getHaloPositions();
        for(int i=alphas.length-1;i>=0;i--){
            if(i>=dial.gmeterPointers.size()||alphas[i]<=0)continue;
            float x=positions[i].x,y=positions[i].y;
            if(Util.round(Util.sqrt(x*x+y*y))==0&&!model.isEnterAnimationPhaseOneRunning())continue;
            g.pushMatrix(Graphics3D.Matrix.VIEW);
            try{
                g.translateMatrix(Graphics3D.Matrix.VIEW,cx,cy,0f);
                g.rotateMatrix(Graphics3D.Matrix.VIEW,Util.toDegrees(Util.atan2(y,x)),0f,0f,1f);
                drawShapes(g,dial.gmeterPointers.get(i),0f,0f,alphas[i]/255f*alpha);
            }finally{g.popMatrix(Graphics3D.Matrix.VIEW);}
        }
    }

    private void drawShapes(Graphics3D g,List<VectorDial.Shape> shapes,float cx,float cy,float alpha)throws DrawableException {
        for(VectorDial.Shape shape:shapes){
            Color4f color=new Color4f(shape.argb);
            if(shape.disc){
                if(builtFace!=null&&builtFace.vectorFill()&&shape==dial.face.get(0))continue;
                if(ellipse==null){ellipse=g.getDrawableManager().createEllipseDrawable();ellipse.setName("VectorDisc");}
                int r=Math.round(shape.width);
                ellipse.set(Math.round(cx-r),Math.round(cy-r),r*2,r*2);ellipse.setColor(color);ellipse.setAlpha(alpha);ellipse.draw();
            }else{
                if(line==null){line=g.getDrawableManager().createPolyLineDrawable();line.setName("VectorLine");}
                Point2f[] points=new Point2f[shape.points()];
                for(int i=0;i<points.length;i++)points[i]=new Point2f(cx+shape.pts[i*2],cy+shape.pts[i*2+1]);
                line.setClosed(shape.closed);line.setCoordinates2D(points);line.setColor(color);
                // This graphics API has no multisample switch for PolyLineDrawable.
                // A faint one-pixel outer stroke softens diagonal pixel edges.
                if(shape.width>0f){line.setStrokeWidth(shape.width+1f);line.setAlpha(alpha*.28f);line.draw();}
                line.setStrokeWidth(shape.width);line.setAlpha(alpha);line.draw();
            }
        }
    }

    static float[] flatDisc(float radius){
        final int segments=180;
        float[] vertices=new float[(segments+1)*4];
        for(int i=0;i<=segments;i++){
            double angle=2.0*Math.PI*i/segments;
            int at=i*4;
            vertices[at]=0f;vertices[at+1]=0f;
            vertices[at+2]=(float)(radius*Math.cos(angle));
            vertices[at+3]=(float)(radius*Math.sin(angle));
        }
        return vertices;
    }
}
