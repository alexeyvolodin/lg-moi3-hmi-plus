/*
 * Decompiled with CFR 0.152.
 */
package moi3.performance;

import moi3.i18n.HmiLanguage;

import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.graphics.Color;
import de.vw.mib.graphics.image.Image;
import de.vw.mib.graphics.image.ImageManager;
import de.vw.mib.widgets.CarImage;
import de.vw.mib.widgets.Container;
import de.vw.mib.widgets.Instruments;
import de.vw.mib.widgets.params.InstrumentsParams;
import de.vw.mib.widgets.AbstractTemplateList;
import de.vw.mib.widgets.AbstractWidget;
import de.vw.mib.widgets.FlowList;
import de.vw.mib.widgets.ListItem;
import de.vw.mib.widgets.SkinHelper;
import de.vw.mib.widgets.SequencedImage;
import de.vw.mib.widgets.StaticImage;
import de.vw.mib.widgets.TextArea;
import de.vw.mib.widgets.TransformContainer;
import de.vw.mib.widgets.interfaces.WidgetCloneFactory;
import de.vw.mib.widgets.interfaces.WidgetCloneable;
import de.vw.mib.widgets.internal.ServiceManager;
import de.vw.mib.widgets.list.ListItemTransfer;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.CommonImageModel;
import de.vw.mib.widgets.models.FlowListModel;
import de.vw.mib.widgets.models.ListItemModel;
import de.vw.mib.widgets.models.ScreenModel;
import de.vw.mib.widgets.models.ScrollbarModel;
import de.vw.mib.widgets.models.StaticImageModel;
import de.vw.mib.widgets.models.TextAreaModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;
import de.vw.mib.widgets.models.WindowWidgetModel;
import de.vw.mib.widgets.params.CarImageParams;
import de.vw.mib.widgets.params.ContainerParams;
import de.vw.mib.widgets.params.ListItemParams;
import de.vw.mib.widgets.params.SequencedImageParams;
import de.vw.mib.widgets.params.StaticImageParams;
import de.vw.mib.widgets.params.TextAreaParams;
import de.vw.mib.widgets.params.TransformContainerParams;
import de.vw.mib.widgets.ui.CarImageUI;
import de.vw.mib.widgets.ui.ContainerUI;
import de.vw.mib.widgets.ui.ListItemUI;
import de.vw.mib.widgets.ui.SequencedImageUI;
import de.vw.mib.widgets.ui.StaticImageUI;
import de.vw.mib.widgets.ui.TextAreaUI;
import de.vw.mib.widgets.ui.TransformContainerUI;
import de.vw.mib.widgets.ui.WidgetUI;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import moi3.performance.FactoryTextStyles;
import moi3.performance.LiveTileSource;
import moi3.performance.PerformanceExtension;
import moi3.performance.PerformanceValues;

final class PerformancePage {
    static final int ANALOG_CLOCK=41;
    static final int TEMPERATURE_SUMMARY=42;
    static final int AUDIO_VU=43, AUDIO_SPECTRUM=44;
    static final int PICTURE_FRAME=45, HMI_MONITOR=46, SIGNAL_SCOPE=47;
    private static boolean audioVisible;
    private static boolean pictureVisible, monitorVisible;

    private static boolean visualizer(int kind){return kind==AUDIO_VU||kind==AUDIO_SPECTRUM;}
    private static boolean instrumentPage(int kind){return kind>=PICTURE_FRAME&&kind<=SIGNAL_SCOPE;}
    private static final String[] TEMPERATURE_SIGNALS={"gearbox","oil","coolant"};
    private static final List<String> MEASURED_TYRES=Arrays.asList("fl","fr","rl","rr");
    private static final String[] TEMPERATURE_ROW_LABELS={"tile.temperature.gearbox","tile.temperature.oil","tile.temperature.coolant"};
    private static final String[] ENGINE_STATE_LABELS={"tile.temperature.engineCold","tile.temperature.engineWarming","tile.temperature.engineReady"};
    private static final String[] FUEL_ROW_LABELS={"tile.fuel","tile.battery"};
    static String title(int kind) { return TilePageVisibility.pageTitle(kind); }

    private static final int FIRST_LABEL_Y = 105;
    private static final int VALUE_GAP = 40;
    private static final int VALUE_HEIGHT = 64;
    private static final int STATUS_Y = 460;
    static PerformanceValues values = PerformanceValues.unavailable("Data unavailable");
    private static final Set<String> visibleSignals = new HashSet<String>();
    private static final List<ViewModel> views = new ArrayList<ViewModel>();
    private static final List<PerformanceItem> fastItems = new ArrayList<PerformanceItem>();
    private static final Map<PerformanceItem,java.util.Collection<String>> readingItems = new LinkedHashMap<>();
    private static boolean readingEvents;
    private static final String[] POSITIONS = new String[]{"frontLeft", "frontRight", "rearLeft", "rearRight"};
    private static final String TYRE_CAR_IMAGE = "PLA/PLA_Car_Ego.png";
    private static final String GENERIC_TYRE_CAR_IMAGE = "0400000000000000/CarImages/" + TYRE_CAR_IMAGE;
    private static final int TYRE_CAR_WIDTH = 220;
    private static final int TYRE_CAR_HEIGHT = 330;
    // The factory bitmap has more transparent padding above the car than below it.
    private static final int TYRE_CAR_PADDING_OFFSET = 27;
    private static final int TYRE_CAR_PIVOT_Y = TYRE_CAR_HEIGHT / 2 + TYRE_CAR_PADDING_OFFSET;
    private static final int TYRE_READOUT_WIDTH = 184;
    private static final int TYRE_READOUT_CLEARANCE = 64;

    PerformancePage() {
    }

    static void beginFrame(Object[] objectArray) {
        visibleSignals.clear();
        audioVisible=false;
        pictureVisible=false;
        monitorVisible=false;
        fastItems.clear();
        readingItems.clear();
        views.clear();
        for (Object object : objectArray) {
            if (!(object instanceof ViewModel)) continue;
            views.add((ViewModel)object);
        }
    }

    static void publishVisibility() {
        LiveTileSource.visible(visibleSignals);
        Set<String> readings=new HashSet<String>();
        boolean eventDispatch=TileReadingUpdates.enabled();
        if(eventDispatch)for(java.util.Collection<String> signals:readingItems.values())readings.addAll(signals);
        readingEvents=LiveTileSource.observe(readings,TileReadingUpdates::receive)&&eventDispatch;
        fastItems.removeIf(item->!pollReadings(item)&&!(item.dial!=null&&item.entrancePending&&item.entranceSelected));
        if(Boolean.getBoolean("moi3.oncar"))PlaybackFeed.visible(audioVisible);
        HmiMonitorPage.visible(monitorVisible);
        PictureFramePage.visible(pictureVisible);
        FastRefresh.want(!fastItems.isEmpty());
    }

    /** Native hosted pages share rendering/data demand, never legacy tree mutation or alias state. */
    static void refreshNative(java.util.Collection<PerformanceItem> items,boolean active) {
        long now=System.nanoTime()/1000000;
        for(PerformanceItem item:items){
            if(!active||!readingVisible(item,now)){
                item.showLoading(false);
                if(item.signalScope!=null)item.signalScope.pause();
                continue;
            }
            // The page itself keeps painting its frame while its content group is hidden.
            java.util.Collection<String> signals=item.signalScope!=null||item.kind==VehicleReadings.SHIFT_LIGHT||LaunchTimer.page(item.kind)
                ?demand(item.kind):item.signals;
            visibleSignals.addAll(signals);
            if(item.signalScope==null&&!signals.isEmpty())readingItems.put(item,signals);
            if(visualizer(item.kind))audioVisible=true;
            if(item.pictureFrame!=null)pictureVisible=true;
            if(item.hmiMonitor!=null)monitorVisible=true;
            item.updateStartup(now);
            item.showLoading(item.selected);
            item.update();
            if(item.isLoading())continue;
            item.entrance();item.repaint();
            if(fastKind(item.kind)||(item.dial!=null&&item.entrancePending&&item.entranceSelected))fastItems.add(item);
        }
    }

    private static boolean readingVisible(PerformanceItem item,long now){
        return item.painted>=0&&hierarchyVisible(item)&&uncovered(item)&&
            (now-item.painted<2000||selectedOnScreen(item));
    }

    /** Provider notifications run here on the framework thread. Read one snapshot for the whole batch. */
    static void readingsChanged(Set<String> changed){
        long now=System.nanoTime()/1000000;
        boolean snapshotReady=false;
        for(Map.Entry<PerformanceItem,java.util.Collection<String>> entry:readingItems.entrySet()){
            PerformanceItem item=entry.getKey();
            if(Collections.disjoint(changed,entry.getValue())||item.isRenderOffscreenContentOnly()||!readingVisible(item,now))continue;
            if(!snapshotReady){
                values=LiveTileSource.readObserved();
                snapshotReady=true;
            }
            boolean wasLoading=item.isLoading();
            item.updateStartup(now);
            if(item.isLoading())continue;
            if(wasLoading)item.showLoading(item.selected);
            item.updateExtrema();
            item.updateReadings();
        }
    }

    private static boolean selectedOnScreen(PerformanceItem item) {
        // A selected page can keep its last rendered frame while the compositor is idle.
        if(!item.selected||item.isRenderOffscreenContentOnly())return false;
        WidgetModel parent=item.getParent();
        ScreenModel screen=item.getScreen();
        if(!(parent instanceof FlowListModel)||screen==null)return false;
        Rectangle bounds=new Rectangle(item.getAbsX(),item.getAbsY(),item.get_width(),item.get_height());
        Rectangle viewport=new Rectangle(parent.getAbsX(),parent.getAbsY(),parent.get_width(),parent.get_height());
        Rectangle visible=bounds.intersection(viewport);
        return onScreen(visible,visible,screen.get_width(),screen.get_height());
    }

    /** Visible-page demand for factory-hosted custom pages. */
    static java.util.Collection<String> demand(int kind){
        if(kind>=3&&kind<=5)return Arrays.asList(new String[]{"gearbox","coolant","oil"}[kind-3]);
        if(kind==TEMPERATURE_SUMMARY)return Arrays.asList(TEMPERATURE_SIGNALS);
        if(kind==2)return Arrays.asList("fl","fr","rl","rr","tyre.target.fl","tyre.target.fr","tyre.target.rl","tyre.target.rr",
            "tyre.status.fl","tyre.status.fr","tyre.status.rl","tyre.status.rr","tfl","tfr","trl","trr");
        if(kind==1)return VehicleReadings.demand(kind);
        if(kind==7)return Arrays.asList("sport.pressure");
        if(kind==8)return Arrays.asList("accel.lateral","accel.longitudinal");
        if(kind==9)return Arrays.asList("sport.power");
        if(kind==10)return Arrays.asList("altitude");
        if(kind==11)return Arrays.asList("steeringWheelAngle");
        if(kind==12)return Arrays.asList("heading");
        if(kind==SIGNAL_SCOPE)return SignalScopePage.demand(TileThemeSettings.scopeSignal(true),TileThemeSettings.scopeSignal(false));
        if(LaunchTimer.page(kind))return Arrays.asList(VehicleReadings.demand(TileThemeSettings.launchSpeedKind()).get(0),"gear.reverse");
        if(kind==ANALOG_CLOCK||visualizer(kind)||instrumentPage(kind))return Collections.emptyList();
        if(kind==VehicleReadings.ENGINE_SPEED)return Collections.singletonList("rpm");
        if(kind==VehicleReadings.SHIFT_LIGHT)return Arrays.asList("rpm",VehicleReadings.demand(TileThemeSettings.shiftSpeedKind()).get(0));
        if(kind>=13)return VehicleReadings.demand(kind);
        return Arrays.asList("power","gearbox","voltage");
    }

    static boolean readingReady(int kind,PerformanceValues values,Map<?,?> feed){
        if(visualizer(kind)||instrumentPage(kind)||LaunchTimer.page(kind))return true;
        if(kind==2){
            for(int i=0;i<MEASURED_TYRES.size();i++)if(!"--".equals(values.tyre(i)))return true;
            return false;
        }
        if(kind>=3&&kind<=5)return !"--".equals(values.temperature(demand(kind).iterator().next()));
        if(kind==TEMPERATURE_SUMMARY){
            for(String signal:TEMPERATURE_SIGNALS)if(!"--".equals(values.temperature(signal)))return true;
            return false;
        }
        if(kind>=7&&kind<=12){
            DialTileReadings reading=DialTileReadings.read(feed,kind);
            return reading.valid&&(kind!=11||Math.abs(reading.value)<=800);
        }
        if(kind==VehicleReadings.SHIFT_LIGHT)return VehicleReadings.dial(feed,VehicleReadings.ENGINE_SPEED).valid;
        if(kind==VehicleReadings.FUEL)return VehicleReadings.percentage(feed,"fuel")!=null||
            VehicleReadings.percentage(feed,"soc")!=null||!"--".equals(VehicleReadings.remaining(feed,0))||
            !"--".equals(VehicleReadings.remaining(feed,1));
        if(ThemeRegistry.gauge(kind)!=null)return VehicleReadings.dial(feed,kind).valid;
        if(kind>=13)return VehicleReadings.text(feed,kind).anyData;
        return !"--".equals(values.power())||!"--".equals(values.gearbox)||!"--".equals(values.voltage);
    }

    /** Use the shared fast tick for dynamic readings and the Gear page. */
    static boolean fastKind(int kind) {
        return kind==1||kind==7||kind==8||kind==9||kind==11||kind==15||kind==20||kind==21||kind==22||kind==25||kind==26||
            kind==VehicleReadings.GEAR||kind==VehicleReadings.REAL_SPEED||kind==VehicleReadings.CLUSTER_SPEED||kind==VehicleReadings.CAR_TORQUE||
            kind==VehicleReadings.ENGINE_SPEED||kind==VehicleReadings.SHIFT_LIGHT||kind==ANALOG_CLOCK||visualizer(kind)||kind==SIGNAL_SCOPE||kind==PICTURE_FRAME||LaunchTimer.page(kind);
    }

    private static boolean pollReadings(PerformanceItem item){
        int kind=item.kind;
        // These pages animate, advance time, or actively sample a source even between callbacks.
        return kind==VehicleReadings.SHIFT_LIGHT||kind==VehicleReadings.TORQUE||kind==VehicleReadings.CAR_TORQUE||
            kind==ANALOG_CLOCK||visualizer(kind)||kind==SIGNAL_SCOPE||kind==PICTURE_FRAME||LaunchTimer.page(kind)||
            !readingEvents&&fastKind(kind);
    }

    /** Event-thread callback at ~10 Hz for visible pages, updating values, text and needles. */
    static void fastTick() {
        if(fastItems.isEmpty())return;
        LiveTileSource.refreshDial();
        for(int i=0;i<fastItems.size();i++){PerformanceItem item=fastItems.get(i);
            if(item.painted<0||!hierarchyVisible(item)||!uncovered(item))continue;
            if(pollReadings(item))item.updateReadings();item.entrance();}
    }

    static boolean onScreen(Rectangle bounds,Rectangle clip,int screenWidth,int screenHeight) {
        return clip.width>0&&clip.height>0&&bounds.width>0&&bounds.height>0&&
            bounds.x<screenWidth&&bounds.y<screenHeight&&bounds.x+bounds.width>0&&bounds.y+bounds.height>0;
    }

    static boolean hierarchyVisible(WidgetModel widgetModel) {
        for (WidgetModel widgetModel2 = widgetModel; widgetModel2 != null; widgetModel2 = widgetModel2.getParent()) {
            if (widgetModel2.is_visible() && widgetModel2.get_alpha() != 0) continue;
            return false;
        }
        return true;
    }

    private static boolean shown(WidgetModel widgetModel) {
        for (WidgetModel widgetModel2 = widgetModel; widgetModel2 != null; widgetModel2 = widgetModel2.getParent()) {
            if (widgetModel2.is_visible() && widgetModel2.get_alpha() != 0) continue;
            return false;
        }
        return true;
    }

    /*
     * WARNING - void declaration
     */
    static boolean coveredBy(WidgetModel item,ViewModel other) {
        boolean cc="SYSTEM_CONTROLCENTER_MAIN".equals(other.get_name());
        boolean menu="vSEATMainMenu".equals(other.get_name())||"vSEATEditHomeScreenTile".equals(other.get_name());
        if(!(cc||menu)||!shown(other))return false;
        WidgetModel content=other;
        if(cc){content=null;for(WidgetModel child:other.getChildren())if(child instanceof WindowWidgetModel){content=child;break;}
            if(content==null||!shown(content))return false;WidgetModel[] refs=((WindowWidgetModel)content).get_contentRefs();
            if(refs!=null&&refs.length>0){boolean active=false;for(WidgetModel ref:refs)if(ref!=null&&ref.is_visible()&&ref.get_alpha()>0){active=true;break;}if(!active)return false;}}
        Set<WidgetModel> path=Collections.newSetFromMap(new IdentityHashMap<WidgetModel,Boolean>());
        for(WidgetModel node=item;node!=null;node=node.getParent())path.add(node);
        WidgetModel common=other;while(common!=null&&!path.contains(common))common=common.getParent();
        if(common==null||common==item||common==other||!(common instanceof ContainerModel))return false;
        WidgetModel a=item,b=other;while(a.getParent()!=common)a=a.getParent();while(b.getParent()!=common)b=b.getParent();
        int first=-1,second=-1,index=0;for(WidgetModel child:((ContainerModel)common).getChildren()){if(child==a)first=index;if(child==b)second=index;index++;}
        if(first<0||second<=first)return false;
        ScreenModel screen=item.getScreen();int width=screen==null?1560:screen.get_width(),height=screen==null?700:screen.get_height();
        int left=Math.max(0,item.getAbsX()),top=Math.max(0,item.getAbsY());
        int right=Math.min(width,item.getAbsX()+item.get_width()),bottom=Math.min(height,item.getAbsY()+item.get_height());
        return right>left&&bottom>top&&content.getAbsX()<=left&&content.getAbsY()<=top&&content.getAbsX()+content.get_width()>=right&&content.getAbsY()+content.get_height()>=bottom;
    }

    private static boolean uncovered(WidgetModel widgetModel) {
        for (ViewModel viewModel : views) {
            if (!PerformancePage.coveredBy(widgetModel, viewModel)) continue;
            return false;
        }
        return true;
    }

    static String visibilityInfo(WidgetModel widgetModel) {
        if (!(widgetModel instanceof PerformanceItem)) {
            return "";
        }
        PerformanceItem performanceItem = (PerformanceItem)widgetModel;
        return " ui=" + performanceItem.getUI().getClass().getSimpleName() + " painted=" + performanceItem.painted;
    }

    private static String tyrePosition(int position) {
        return TileText.text("tile.position."+POSITIONS[position]);
    }

    private static TextArea text(String string, String string2, int n, int n2, int n3, int n4, TextAreaModel textAreaModel) {
        return text(string,string2,n,n2,n3,n4,textAreaModel,false);
    }
    static TextArea text(String string, String string2, int n, int n2, int n3, int n4, TextAreaModel textAreaModel,boolean header) {
        TextAreaParams textAreaParams = header?FactoryTextStyles.copyHeader(textAreaModel):FactoryTextStyles.copy(textAreaModel);
        textAreaParams.x = n;
        textAreaParams.y = n2;
        textAreaParams.width = n3;
        textAreaParams.height = n4;
        textAreaParams.text = string2;
        TextArea textArea = new TextArea();
        textArea.init(textAreaParams, string, 0);
        textArea.setUI(new TextAreaUI());
        return textArea;
    }

    private static void sizeText(TextArea text,int pixels){
        de.vw.mib.graphics.font.FontAttribs font=new de.vw.mib.graphics.font.FontAttribs(text.get_font());
        font.setSize(pixels);
        text.set_font(font);
    }

    private static TextArea shiftCaption(String name,String value,int center,int y,TextAreaModel style,boolean bold){
        TextArea caption=text(name,value,center-100,y,200,49,style);
        de.vw.mib.graphics.font.FontAttribs font=new de.vw.mib.graphics.font.FontAttribs(caption.get_font());
        font.setSize(36);
        if(bold)font.setStyle(font.getStyle()|de.vw.mib.graphics.font.Font.STYLE_BOLD);
        caption.set_font(font);
        caption.set_alignmentHorizontal(1);
        caption.set_alignmentVertical(1);
        caption.set_baselineOffset(0);
        caption.set_visible(false);
        return caption;
    }

    /** The overhead ego vehicle from the factory parking-assist screen. */
    private static TransformContainer tyreCar(int centerX, int display) {
        ImageManager images = ServiceManager.imageManager;
        if (images == null || ServiceManager.configurationManager == null) return null;
        CarImageParams params = new CarImageParams();
        params.layoutable = false;
        params.width = TYRE_CAR_WIDTH;
        params.height = TYRE_CAR_HEIGHT;
        params.scaleMode = CommonImageModel.SCALE_MODE_FIT;
        String carPath = SkinHelper.getRelativeCarSpecificWidgetDataPath(SkinHelper.WIDGET_ID_CAR_IMAGE, TYRE_CAR_IMAGE);
        if (hasTyreCarImage(images, carPath)) {
            params.imageType = CommonImageModel.IMAGE_TYPE_CAR;
            params.imageFile = TYRE_CAR_IMAGE;
        } else if (hasTyreCarImage(images, GENERIC_TYRE_CAR_IMAGE)) {
            params.imageType = CommonImageModel.IMAGE_TYPE_COMMON;
            params.imageFile = GENERIC_TYRE_CAR_IMAGE;
        } else {
            return null;
        }
        CarImage car = new CarImage();
        car.init(params, "Tyres_Car", 0);
        car.setUI(new CarImageUI());
        TransformContainerParams rotated = new TransformContainerParams();
        rotated.layoutable = false;
        rotated.x = centerX - TYRE_CAR_WIDTH / 2;
        rotated.width = TYRE_CAR_WIDTH;
        rotated.height = TYRE_CAR_HEIGHT;
        rotated.pivotX = 0.5f;
        rotated.pivotY = (float) TYRE_CAR_PIVOT_Y / TYRE_CAR_HEIGHT;
        rotated.rotationZ = tyreSlantAngle(display);
        TransformContainer container = new TransformContainer();
        container.init(rotated, "Tyres_SlantedCar", 0);
        container.setUI(new TransformContainerUI());
        container.setChildren(new WidgetModel[]{car});
        return container;
    }

    static float tyreSlantAngle(int display) {
        return (float) Math.toDegrees(Math.atan(ThemeFit.SHEAR[ThemeFit.slot(display)]));
    }

    private static int tyreAxle(int wheel) {
        return TYRE_CAR_HEIGHT * (wheel < 2 ? 49 : 91) / 100;
    }

    /** A horizontal readout moves along the same slant as the car's centreline. */
    static int tyreLeanOffset(int display, int yFromPivot) {
        return Math.round(-ThemeFit.SHEAR[ThemeFit.slot(display)] * yFromPivot);
    }

    /** Work in the factory view's coordinates, including the cropped outer tile canvases. */
    static int tyreReadoutWidth(int display, int centerX, int viewOffset, int height) {
        int slot = ThemeFit.slot(display);
        int carTop = (height - TYRE_CAR_HEIGHT) / 2 - TYRE_CAR_PADDING_OFFSET;
        float width = TYRE_READOUT_WIDTH;
        for (int wheel = 0; wheel < 4; wheel += 2) {
            int axle = tyreAxle(wheel), top = carTop + axle - 25, bottom = top + 50;
            int center = centerX + viewOffset + tyreLeanOffset(display, axle - TYRE_CAR_PIVOT_Y);
            float left = Math.max(ThemeFit.CLIP_LEFT[slot], ThemeFit.LEFT_A[slot] + ThemeFit.LEFT_B[slot] * top);
            float right = Math.min(ThemeFit.CLIP_RIGHT[slot], ThemeFit.RIGHT_A[slot] + ThemeFit.RIGHT_B[slot] * bottom);
            if (wheel >= 2) right = Math.min(right, ThemeFit.DOTS_A[slot] + ThemeFit.DOTS_B[slot] * bottom);
            width = Math.min(width, Math.min(center - TYRE_READOUT_CLEARANCE - left - 8,
                right - center - TYRE_READOUT_CLEARANCE - 8));
        }
        return Math.max(16, (int) Math.floor(width));
    }

    private static boolean hasTyreCarImage(ImageManager images, String path) {
        try {
            return images.getImageFromCommonSkin(path) != null;
        } catch (IOException unavailable) {
            return false;
        }
    }

    /** Pointer slots only select what the vector UI shows; the dial itself is drawn from the theme file. G-meter keeps four slots, scalar dials a pointer and an idle slot. */
    private static Image[] pointerImages(int kind){
        if(ThemeRegistry.gmeter(kind))return new Image[]{new Image(),new Image(),new Image(),new Image()};
        return new Image[]{new Image(),new Image()};
    }

    /** The one dial constructor: a vector-drawn dial at the shared size (face, pointer and foreground come from the theme file). */
    private static Instruments instrument(int kind,int x,int y,int size) {
        String gauge=ThemeRegistry.gauge(kind);
        InstrumentsParams ip=new InstrumentsParams();ip.x=x;ip.y=y;ip.width=size;ip.height=size;ip.layoutable=false;
        ip.backgroundImage=new Image();ip.backgroundColor=Color.WHITE;ip.foregroundImage=new Image();ip.foregroundColor=Color.WHITE;
        ip.mode=ThemeRegistry.mode(kind);ip.radiusDrawingArea=100;ip.valueMin=0;ip.valueMax=1000;ip.value=0;ip.valueAngle=0;ip.valuesPerRound=360;
        ip.scaleParams=new int[]{ThemeRegistry.scaleStart(kind),ThemeRegistry.scaleEnd(kind)};ip.scaleValues=new int[]{0,1000};ip.scaleStrokeAngles=new int[0];ip.scaleStrokeTypes=new int[0];
        ip.scaleStrokeColors=new Color[]{Color.WHITE,Color.ORANGE};ip.scaleStrokeImages=new Image[]{new Image(),new Image(),new Image()};ip.warningZoneAngles=new int[0];
        ip.pointerColors=new Color[]{Color.WHITE,Color.WHITE,Color.WHITE,Color.WHITE};ip.pointerImages=PerformancePage.pointerImages(kind);ip.pointerIdx=ThemeRegistry.pointerIdx(kind);
        ip.haloAlphas=new int[]{255,235,215,195,175,155,135,115,95,75,55,35,15,0};
        EntranceInstruments.configure(ip);
        Instruments result=new Instruments();result.init(ip,"DialTile_Instrument",0);result.setUI(new VectorInstrumentsUI(gauge));return result;
    }

    /** Scale number i (0..4) a dial page starts with: the temperature pages, the boost page and the power page have a fixed scale; the others are written from their reading. */
    static String initialScaleLabel(int n,int i){
        if(n>=3&&n<=5)return String.valueOf(-20+200*i/4);
        if(n==7)return i==0?"0":i==4?"3":String.valueOf(3*i/4.0);
        if(n==9)return PerformanceValues.scaleLabel(Math.round(DialTileReadings.powerAxisMax(TileThemeSettings.powerInHorsepower())*i/4));
        return "";
    }

    /** Theme or option change: the vector UI notices the new style revision on its next paint and rebuilds. */
    private static void styleInstrument(Instruments dial) {
        dial.repaint();
    }

    /** Construct only: the native tile handler/LUT owns initialization and activation. */
    static PerformanceItem makeNative(int n,int n2,int n3,FactoryTextStyles factoryTextStyles,StaticImageModel staticImageModel,int dialShift,int displayPosition,ListItemParams listItemParams,SequencedImageParams loadingParams,TileStartup startup,Image[] photoButtonBackgrounds) {
        listItemParams.width = n2;
        listItemParams.height = n3;
        listItemParams.layoutable = false;
        PerformanceItem performanceItem = new PerformanceItem();
        performanceItem.kind = n;
        performanceItem.startup=startup;
        performanceItem.signals=demand(n);
        performanceItem.titleTemplate=factoryTextStyles.title;
        performanceItem.init(listItemParams, n == 2 ? "Local_Tyres_Page" : (n == 0 ? "Local_Performance_Page" : "Local_Performance_Dial_Page"), 0);
        performanceItem.setUI(new ItemUI());
        StaticImageParams staticImageParams = new StaticImageParams();
        staticImageParams.width = n2;
        staticImageParams.height = n3;
        staticImageParams.layoutable = false;
        TileBackgroundLayout.apply(staticImageParams, staticImageModel, n2);
        staticImageParams.image = staticImageModel.get_image();
        staticImageParams.gradient = staticImageModel.get_gradient();
        staticImageParams.gradientColors = staticImageModel.get_gradientColors();
        staticImageParams.color = staticImageModel.get_color();
        staticImageParams.blendColor = staticImageModel.get_blendColor();
        staticImageParams.blendMode = staticImageModel.get_blendMode();
        staticImageParams.colorEnabled = staticImageModel.is_colorEnabled();
        StaticImage staticImage = new StaticImage();
        staticImage.init(staticImageParams, "Performance_Background", 0);
        staticImage.setUI(new StaticImageUI());
        performanceItem.backgroundModel=staticImageModel;performanceItem.backgroundWidget=staticImage;
        int n4 = factoryTextStyles.left + dialShift - 60;
        int n5 = n2 - n4 - 24;
        ArrayList<AbstractWidget> arrayList = new ArrayList<AbstractWidget>();
        arrayList.add(staticImage);
        performanceItem.title = PerformancePage.text("Performance_Title", title(n), n4, factoryTextStyles.titleY, n5, factoryTextStyles.titleHeight, factoryTextStyles.title,true);
        arrayList.add(performanceItem.title);FactoryTextStyles.log("title widget kind="+n+" "+FactoryTextStyles.describe(performanceItem.title));
        int statusY=460;
        // One blank text line separates a text-only page title from its first data row.
        int textTop=Math.max(145,factoryTextStyles.titleY+factoryTextStyles.titleHeight+44);
        String gauge=ThemeRegistry.gauge(n);
        if(gauge!=null){
            int dialTop=DialLayout.topBelowTitle(factoryTextStyles.titleY,factoryTextStyles.titleHeight,factoryTextStyles.title.get_lineSpacing());
            int size=DialLayout.size(n2,n3,dialTop),dialY=DialLayout.y(n3,dialTop,size),centerRow=DialLayout.centerY(dialY,size);
            statusY=centerRow+DialLayout.STATUS_DY;
            n4=DialLayout.x(n2,size)+dialShift-60;n5=size;
            performanceItem.dial=PerformancePage.instrument(n,n4,dialY,size);arrayList.add(performanceItem.dial);
            if("scalar".equals(VectorDial.classOf(gauge))){
                boolean temperatureScale=n>=3&&n<=5;
                boolean vehicleScale=n==1||n>=VehicleReadings.SOC;
                if(temperatureScale)performanceItem.scaleLabels=new TextArea[5];
                performanceItem.dialLabels=new TextArea[5];
                for(int i=0;i<performanceItem.dialLabels.length;i++){
                    int step=i*4;
                    String initial=initialScaleLabel(n,i);
                    TextArea label=PerformancePage.text("Performance_Dial_Scale_"+step,initial,0,0,100,44,factoryTextStyles.unit);
                    label.set_alignmentHorizontal(1);arrayList.add(label);
                    performanceItem.dialLabels[i]=label;
                    if(temperatureScale)performanceItem.scaleLabels[i]=label;
                }
                if(n==9)performanceItem.updateScaleLabels(0,DialTileReadings.powerAxisMax(TileThemeSettings.powerInHorsepower()));
                if(vehicleScale)performanceItem.updateScaleLabels(VehicleReadings.dial(LiveTileSource.dialFeed,n,
                    n==VehicleReadings.RSI_POWER&&TileThemeSettings.powerInHorsepower()));
                performanceItem.placeScaleLabels(n4,centerRow,size);
            }
            int readoutOffset=n==8?60:0; // Keep full-height digits clear of the G-meter centre cross.
            TextArea valueText=PerformancePage.text("DialTile_Value","--",n4+size/2-150,centerRow+DialLayout.VALUE_DY+readoutOffset,300,74,factoryTextStyles.value);valueText.set_alignmentHorizontal(1);arrayList.add(valueText);
            TextArea unitText=PerformancePage.text("DialTile_Unit","",n4+size/2-100,centerRow+DialLayout.UNIT_DY+readoutOffset,200,50,factoryTextStyles.unit);unitText.set_alignmentHorizontal(1);arrayList.add(unitText);
            if(n==1||n>=7){performanceItem.donorValue=valueText;performanceItem.donorUnit=unitText;}else{performanceItem.voltage=valueText;performanceItem.voltageUnit=unitText;}
            String iconUri=TileIcons.dialUri(gauge);
            de.vw.mib.widgets.params.DynamicImageParams icon=new de.vw.mib.widgets.params.DynamicImageParams();icon.x=n4+size/2-32;icon.y=centerRow+DialLayout.ICON_DY;icon.width=64;icon.height=64;icon.layoutable=false;
            icon.imageResource=iconUri==null?null:new org.dsi.ifc.global.ResourceLocator(0,iconUri);icon.prescaleResource=false;
            de.vw.mib.widgets.DynamicImage widget=new de.vw.mib.widgets.DynamicImage();widget.init(icon,"Performance_Dial_Icon",0);widget.setUI(new de.vw.mib.widgets.ui.DynamicImageUI());arrayList.add(widget);performanceItem.icon=widget;
        } else if(visualizer(n)){
            performanceItem.visualizerFace=VisualizerPage.add(arrayList,n==AUDIO_SPECTRUM,n2,n3,displayPosition,
                performanceItem.title,factoryTextStyles.unit,factoryTextStyles.value);
        } else if(n==PICTURE_FRAME){
            performanceItem.pictureFrame=PictureFramePage.add(arrayList,n2,n3,displayPosition,
                staticImage,performanceItem.title,factoryTextStyles.unit,photoButtonBackgrounds);
        } else if(n==HMI_MONITOR){
            performanceItem.hmiMonitor=HmiMonitorPage.add(arrayList,n2,n3,displayPosition,
                performanceItem.title,factoryTextStyles.unit,factoryTextStyles.value);
        } else if(n==SIGNAL_SCOPE){
            performanceItem.signalScope=SignalScopePage.add(arrayList,n2,n3,displayPosition,textTop,
                factoryTextStyles.unit,factoryTextStyles.value);
        } else if(n==ANALOG_CLOCK){
            int dialTop=DialLayout.topBelowTitle(factoryTextStyles.titleY,factoryTextStyles.titleHeight,factoryTextStyles.title.get_lineSpacing());
            int size=DialLayout.size(n2,n3,dialTop);
            int left=DialLayout.x(n2,size)+dialShift-60;
            int top=DialLayout.y(n3,dialTop,size);
            Image artwork=TileIcons.dialFace(TileThemeSettings.dialFace());
            StaticImage dialFace=ClusterPixelControl.image("Time_DialFace",artwork==null?new Image():artwork,Color.WHITE,left,top,size,size);
            dialFace.set_visible(artwork!=null);
            performanceItem.clockArtwork=dialFace;
            arrayList.add(dialFace);
            StaticImage face=ClusterPixelControl.image("Time_AnalogClock",new Image(),Color.WHITE,left,top,size,size);
            performanceItem.clockUI=new AnalogClockUI();
            face.setUI(performanceItem.clockUI);
            performanceItem.clockFace=face;
            arrayList.add(face);
        } else if(n==VehicleReadings.SHIFT_LIGHT){
            int[] barBounds=ShiftLightLayout.bar(n2,staticImageModel.get_width(),dialShift,displayPosition);
            int left=barBounds[0],width=barBounds[1],barHeight=32;
            int top=Math.max(118,factoryTextStyles.titleY+factoryTextStyles.titleHeight+34);
            ShiftLightUI bar=new ShiftLightUI(width,barHeight);
            performanceItem.shiftCue=new ShiftCue();
            performanceItem.shiftRedLabels=new ArrayList<>(2);
            performanceItem.shiftPosition=displayPosition;
            performanceItem.shiftTrack=ClusterPixelControl.image("Shift_Tachometer",new Image(),Color.WHITE,left,top+58,width,barHeight);
            performanceItem.shiftTrack.setUI(bar);
            arrayList.add(performanceItem.shiftTrack);
            for(int i=0;i<=VehicleReadings.RPM_MAX/1000;i++){
                int rpm=i*1000;
                TextArea tick=text("Shift_RPM_"+i,Integer.toString(i),left+bar.labelX(rpm)-20,top+10,40,42,factoryTextStyles.value);
                sizeText(tick,30);
                tick.set_alignmentHorizontal(1);
                tick.set_alignmentVertical(1);
                tick.set_baselineOffset(0);
                if(rpm>=VehicleReadings.RPM_REDLINE){
                    tick.set_colorForeground(Color.RED);
                    performanceItem.shiftRedLabels.add(tick);
                }
                arrayList.add(tick);
            }
            int center=left+width/2;
            TextArea scaleUnit=text("Shift_RPM_Unit","rpm \u00d7 1000",left+width-180,top-12,180,44,factoryTextStyles.unit);
            sizeText(scaleUnit,26);
            scaleUnit.set_colorForeground(Color.WHITE);
            scaleUnit.set_alignmentHorizontal(2);
            arrayList.add(scaleUnit);
            performanceItem.shiftPrompt=shiftCaption("Shift_Cue","SHIFT",center,top+99,factoryTextStyles.value,true);
            performanceItem.shiftUnavailable=shiftCaption("Shift_RPM_Unavailable","--",center,top+99,factoryTextStyles.value,false);
            arrayList.add(performanceItem.shiftPrompt);
            arrayList.add(performanceItem.shiftUnavailable);
            performanceItem.donorValue=text("Shift_Speed","--",center-140,top+132,280,145,factoryTextStyles.value);
            performanceItem.donorValue.set_alignmentHorizontal(1);
            sizeText(performanceItem.donorValue,104);
            performanceItem.donorValue.set_baselineOffset(0);
            arrayList.add(performanceItem.donorValue);
            performanceItem.donorUnit=text("Shift_Speed_Unit","km/h",center-100,top+267,200,50,factoryTextStyles.value);
            sizeText(performanceItem.donorUnit,34);
            performanceItem.donorUnit.set_alignmentHorizontal(1);
            arrayList.add(performanceItem.donorUnit);
        } else if(n==VehicleReadings.FUEL||n==TEMPERATURE_SUMMARY){
            boolean fuel=n==VehicleReadings.FUEL;
            String[] labels=fuel?FUEL_ROW_LABELS:TEMPERATURE_ROW_LABELS;
            performanceItem.levelLabels=new TextArea[labels.length];
            performanceItem.levelValues=new TextArea[labels.length];
            performanceItem.levelAmounts=fuel?new TextArea[labels.length]:null;
            performanceItem.levelTracks=new StaticImage[labels.length];
            int[] bounds=ShiftLightLayout.bar(n2,staticImageModel.get_width(),dialShift,displayPosition);
            int left=bounds[0],width=bounds[1];
            for(int i=0;i<labels.length;i++){
                int y=textTop+i*performanceItem.levelPitch();
                performanceItem.levelLabels[i]=text("Level_Label_"+i,TileText.text(labels[i]),left+14,y,width-168,44,factoryTextStyles.unit);
                performanceItem.levelValues[i]=text("Level_Value_"+i,"--",left+width-154,y,140,44,factoryTextStyles.unit);
                performanceItem.levelValues[i].set_alignmentHorizontal(2);
                performanceItem.levelTracks[i]=ClusterPixelControl.image("Level_Track_"+i,new Image(),Color.WHITE,left,y+performanceItem.levelTrackOffset(),width,20);
                performanceItem.levelTracks[i].setUI(new ShiftLightUI(width,20,false));
                arrayList.add(performanceItem.levelLabels[i]);
                arrayList.add(performanceItem.levelValues[i]);
                arrayList.add(performanceItem.levelTracks[i]);
                if(fuel){
                    performanceItem.levelAmounts[i]=text("Level_Amount_"+i,"",left+14,y+92,width-28,44,factoryTextStyles.unit);
                    performanceItem.levelAmounts[i].set_alignmentHorizontal(2);
                    performanceItem.levelAmounts[i].set_visible(false);
                    arrayList.add(performanceItem.levelAmounts[i]);
                    if(i==1)performanceItem.showLevelRow(i,false);
                }
            }
            if(!fuel){
                performanceItem.engineStatus=text("Engine_Status","",left+14,performanceItem.engineStatusY(textTop),width-28,44,factoryTextStyles.unit);
                performanceItem.engineColor=performanceItem.engineStatus.get_colorForeground();
                arrayList.add(performanceItem.engineStatus);
            }
        } else if(LaunchTimer.page(n)){
            // Launch timer: time, status, one level bar between the segment speeds and the session best, in the rows of the overview pages.
            LaunchTimer timer=LaunchTimer.forPage(n,TileThemeSettings.launchSpeedKind());
            int[] bounds=ShiftLightLayout.bar(n2,staticImageModel.get_width(),dialShift,displayPosition);
            // The best row sits lower than the overview rows: 6 px less width keep its value clear of the slanted right edge.
            int left=bounds[0],width=bounds[1]-6;
            performanceItem.launchTime=text("Launch_Time","--",left+14,textTop,width-28,130,factoryTextStyles.value);
            sizeText(performanceItem.launchTime,96);
            performanceItem.launchTime.set_alignmentVertical(1);
            performanceItem.launchTime.set_baselineOffset(0);
            performanceItem.launchStatus=text("Launch_Status","",left+14,textTop,width-28,44,factoryTextStyles.unit);
            performanceItem.launchStatusColor=performanceItem.launchStatus.get_colorForeground();
            performanceItem.launchTrack=ClusterPixelControl.image("Launch_Track",new Image(),Color.WHITE,left,textTop,width,20);
            performanceItem.launchTrack.setUI(new ShiftLightUI(width,20,false));
            performanceItem.launchStart=text("Launch_Start",Integer.toString((int)timer.from),left+14,textTop,140,44,factoryTextStyles.unit);
            performanceItem.launchEnd=text("Launch_End",Integer.toString((int)timer.target),left+width-154,textTop,140,44,factoryTextStyles.unit);
            performanceItem.launchEnd.set_alignmentHorizontal(2);
            // The divider is the same bar widget as the level bar, 2 px high and never filled.
            performanceItem.launchRule=ClusterPixelControl.image("Launch_Rule",new Image(),Color.WHITE,left,textTop,width,2);
            performanceItem.launchRule.setUI(new ShiftLightUI(width,2,false));
            performanceItem.launchBestLabel=text("Launch_Best_Label",TileText.text("tile.launch.best"),left+14,textTop,width-168,44,factoryTextStyles.value);
            performanceItem.launchBest=text("Launch_Best","--",left+width-154,textTop,140,44,factoryTextStyles.value);
            performanceItem.launchBest.set_alignmentHorizontal(2);
            performanceItem.placeLaunch(textTop);
            arrayList.add(performanceItem.launchTime);
            arrayList.add(performanceItem.launchStatus);
            arrayList.add(performanceItem.launchTrack);
            arrayList.add(performanceItem.launchStart);
            arrayList.add(performanceItem.launchEnd);
            arrayList.add(performanceItem.launchRule);
            arrayList.add(performanceItem.launchBestLabel);
            arrayList.add(performanceItem.launchBest);
        } else if (n >= 16) {
            // Text pages: label/value rows, no dial. Unavailable rows show --.
            int rows=4;performanceItem.rowLabels=new TextArea[rows];performanceItem.rowValues=new TextArea[rows];
            int pitch=Math.min(80,(n3-textTop-80)/(rows-1));
            for (int i = 0; i < rows; ++i) {
                int y = textTop + i * pitch;
                performanceItem.rowLabels[i] = PerformancePage.text("VehicleText_Label_" + i, "", n4, y, n5, 44, factoryTextStyles.unit);
                arrayList.add(performanceItem.rowLabels[i]);
                performanceItem.rowValues[i] = PerformancePage.text("VehicleText_Value_" + i, "--", n4, y + 36, n5, 44, factoryTextStyles.value);
                arrayList.add(performanceItem.rowValues[i]);
            }
        } else if (n == 2) {
            performanceItem.tyres = new TextArea[4];
            performanceItem.tyreUnits = new TextArea[4];
            performanceItem.tyreTargets = new TextArea[4];
            performanceItem.tyreMeasuredColor = factoryTextStyles.value.get_colorForeground();
            performanceItem.tyreReadoutWidth = TYRE_READOUT_WIDTH;
            // The two outer tiles are clipped at the screen edge opposite the slanted border.
            int edgeAdjustment = displayPosition == 0 ? -24 : displayPosition == 5 ? 24 : 0;
            int centerX = n2 / 2 + dialShift - 60 + edgeAdjustment;
            performanceItem.tyreCar = tyreCar(centerX, displayPosition);
            if (performanceItem.tyreCar != null) {
                arrayList.add(performanceItem.tyreCar);
                performanceItem.tyreTemperatures = new TextArea[4];
                TextArea sharedUnit = PerformancePage.text("Tyres_SharedUnit", "", centerX - 60, n3 - 90, 120, 44, factoryTextStyles.unit);
                sharedUnit.set_alignmentHorizontal(1);
                performanceItem.tyreSharedUnit = sharedUnit;
                arrayList.add(sharedUnit);
                int frontOffset = tyreLeanOffset(displayPosition, tyreAxle(0) - TYRE_CAR_PIVOT_Y);
                int rearOffset = tyreLeanOffset(displayPosition, tyreAxle(2) - TYRE_CAR_PIVOT_Y);
                int width = tyreReadoutWidth(displayPosition, centerX, 60 - dialShift, n3);
                performanceItem.tyreReadoutWidth = width;
                for (int i = 0; i < POSITIONS.length; i++) {
                    int axleCenter = centerX + (i < 2 ? frontOffset : rearOffset);
                    int x = i % 2 == 0 ? axleCenter - TYRE_READOUT_CLEARANCE - width : axleCenter + TYRE_READOUT_CLEARANCE;
                    TextArea pressure = PerformancePage.text("Tyres_Pressure_" + i, "--", x, 0, width, 50, factoryTextStyles.unit);
                    TextArea target = PerformancePage.text("Tyres_Target_" + i, "", x, 0, width, 50, factoryTextStyles.unit);
                    TextArea unit = PerformancePage.text("Tyres_Unit_" + i, "", x, 0, width, 44, factoryTextStyles.unit);
                    TextArea temperature = PerformancePage.text("Tyres_Temperature_" + i, "", x, 0, width, 44, factoryTextStyles.unit);
                    pressure.set_alignmentHorizontal(1);
                    unit.set_alignmentHorizontal(1);
                    temperature.set_alignmentHorizontal(1);
                    performanceItem.tyres[i] = pressure;
                    performanceItem.tyreTargets[i] = target;
                    performanceItem.tyreUnits[i] = unit;
                    performanceItem.tyreTemperatures[i] = temperature;
                    arrayList.add(pressure);
                    arrayList.add(target);
                    arrayList.add(unit);
                    arrayList.add(temperature);
                }
            } else {
                performanceItem.tyreLabels = new TextArea[4];
                for (int i = 0; i < POSITIONS.length; ++i) {
                    int n6 = textTop + i * 80;
                    performanceItem.tyreLabels[i] = PerformancePage.text("Tyres_Position_" + i, tyrePosition(i), n4, n6, n5, 42, factoryTextStyles.unit);
                    arrayList.add(performanceItem.tyreLabels[i]);
                    performanceItem.tyres[i] = PerformancePage.text("Tyres_Pressure_" + i, "--", n4, n6 + 40, 184, 64, factoryTextStyles.unit);
                    arrayList.add(performanceItem.tyres[i]);
                    performanceItem.tyreTargets[i] = PerformancePage.text("Tyres_Target_" + i, "", n4, n6 + 40, 184, 64, factoryTextStyles.unit);
                    arrayList.add(performanceItem.tyreTargets[i]);
                    performanceItem.tyreUnits[i] = PerformancePage.text("Tyres_Unit_" + i, "", n4 + 200, n6 + 40 + factoryTextStyles.unitBaseline, n5 - 200, 64, factoryTextStyles.unit);
                    arrayList.add(performanceItem.tyreUnits[i]);
                }
            }
        } else if (n == 0) {
            TextArea[] textAreaArray = new TextArea[3];
            String[] stringArray = new String[]{"RPM", "Gearbox", "Voltage"};
            String[] stringArray2 = new String[]{TileText.text("tile.powerMeter"), TileText.text("tile.gearboxTemperature"), title(1)};
            String[] stringArray3 = new String[]{"", "", ""};
            performanceItem.labels = new TextArea[3];
            performanceItem.units = new TextArea[3];
            for (int i = 0; i < 3; ++i) {
                int n7 = 105 + i * 104;
                int n8 = n7 + 40;
                performanceItem.labels[i] = PerformancePage.text("Performance_" + stringArray[i] + "_Label", stringArray2[i], n4, n7, n5, 42, factoryTextStyles.unit);
                arrayList.add(performanceItem.labels[i]);
                textAreaArray[i] = PerformancePage.text("Performance_" + stringArray[i], "--", n4, n8, 184, 64, factoryTextStyles.value);
                arrayList.add(textAreaArray[i]);
                performanceItem.units[i] = PerformancePage.text("Performance_" + stringArray[i] + "_Unit", stringArray3[i], n4 + 200, n8 + factoryTextStyles.unitBaseline, n5 - 200, 64, factoryTextStyles.unit);
                arrayList.add(performanceItem.units[i]);
            }
            performanceItem.rpm = textAreaArray[0];
            performanceItem.gearbox = textAreaArray[1];
            performanceItem.voltage = textAreaArray[2];
        }
        if(n<7){
            performanceItem.status = PerformancePage.text("Performance_Status", "", n4, statusY, n5, 38, factoryTextStyles.unit);
            arrayList.add(performanceItem.status);
        }
        ContainerParams contentParams=new ContainerParams();
        contentParams.width=n2;
        contentParams.height=n3;
        contentParams.layoutable=false;
        Container content=performanceItem.content=new Container();
        content.init(contentParams,"TilePageContent",0);
        content.setUI(new ContainerUI());
        content.setChildren(arrayList.subList(2,arrayList.size()).toArray(new WidgetModel[0]));
        SequencedImage loading=performanceItem.loading=new SequencedImage();
        loading.init(loadingParams,"TileLoading",0);
        loading.setUI(new SequencedImageUI());
        WidgetModel[] layers=performanceItem.pictureFrame==null?
            new WidgetModel[]{staticImage,performanceItem.title,content,loading}:
            new WidgetModel[]{staticImage,performanceItem.pictureFrame.background(),performanceItem.title,content,loading};
        performanceItem.setChildren(layers);
        // Where the optional tile theme would put its panel; nothing is built here (Standard builds no theme objects).
        performanceItem.themeWidth=n2;
        performanceItem.themeX=dialShift-60-(displayPosition==0?18:0);
        performanceItem.themeStyles=factoryTextStyles;
        performanceItem.themeDisplay=displayPosition;
        performanceItem.applyTheme();
        performanceItem.updateStartup(-1);
        performanceItem.showLoading(false);
        performanceItem.update();
        return performanceItem;
    }

    private static final class ItemUI
    implements WidgetUI {
        private final ListItemUI factory = new ListItemUI();

        private ItemUI() {
        }

        @Override
        public void init() {
            this.factory.init();
        }

        @Override
        public void deInit() {
            this.factory.deInit();
        }

        @Override
        public WidgetModel getWidget() {
            return this.factory.getWidget();
        }

        @Override
        public void setWidget(WidgetModel widgetModel) {
            this.factory.setWidget(widgetModel);
        }

        @Override
        public void paint(Graphics3D graphics3D, ViewModel viewModel, WidgetModel widgetModel, Rectangle rectangle, Rectangle rectangle2, boolean bl, float f, int n) {
            ScreenModel screenModel = widgetModel.getScreen();
            if (!((ListItemModel)widgetModel).isRenderOffscreenContentOnly() && f > 0.0f && PerformancePage.hierarchyVisible(widgetModel) && PerformancePage.onScreen(rectangle2, rectangle, screenModel == null ? 1560 : screenModel.get_width(), screenModel == null ? 700 : screenModel.get_height())) {
                ((PerformanceItem)widgetModel).painted = System.nanoTime() / 1000000L;
            }
            this.factory.paint(graphics3D, viewModel, widgetModel, rectangle, rectangle2, bl, f, n);
        }
    }

    static final class PerformanceItem
    extends ListItem {
        int kind;
        int photoPosition;
        TileStartup startup;
        java.util.Collection<String> signals;
        Container content;
        SequencedImage loading;
        boolean selected;

        private java.util.Collection<String> primarySignals(){
            if(kind==2)return MEASURED_TYRES; // Targets, warnings and temperatures are supplementary.
            if(kind==VehicleReadings.SHIFT_LIGHT)return Collections.singletonList("rpm");
            if(kind==VehicleReadings.GEAR)return Arrays.asList("gear.current","gear.mode","gear.reverse");
            return signals;
        }

        void updateStartup(long now){
            if(startup.state()==TileStartup.State.READY)return;
            if(dial!=null||kind==ANALOG_CLOCK||instrumentPage(kind)||LaunchTimer.page(kind)){
                // The dial face can render before its reading is available.
                startup.observe(true,false,now);
                return;
            }
            Map<?,?> feed=LiveTileSource.dialFeed;
            startup.observe(readingReady(kind,values,feed),
                LiveTileSource.PRESENT&&TileStartup.canWait(feed,primarySignals(),false),now);
        }

        boolean isLoading(){return startup.state()==TileStartup.State.LOADING;}
        void showLoading(boolean animate){
            boolean pending=isLoading();
            content.set_visible(!pending);
            loading.set_visible(pending&&selected);
            // Offscreen clones keep a drawable frame for re-entry, but do not loop.
            loading.set_repeat(pending&&selected&&animate);
        }

        Set<Integer> entrances=new HashSet<Integer>();
        final EntranceInstruments entrance=new EntranceInstruments();
        VisualizerPage.AudioFace visualizerFace;
        PictureFramePage.Face pictureFrame;
        HmiMonitorPage.Face hmiMonitor;
        SignalScopePage signalScope;
        boolean entranceSelected,entrancePending=true,entranceStarted;
        // Optional tile theme (see TileTheme): null, zero or NaN (the axis last written) unless a theme other than Standard was ever shown on this page.
        ThemePanel theme;
        WidgetModel[] themeClassic;boolean[] themeShown;boolean themeHidden;
        /** Ring on a dial face: the standard dial is kept as the face (see TileTheme), and the axis its scale numbers were last written for. */
        boolean themeFace,themeAxisBands;double themeAxisMin=Double.NaN,themeAxisMax=Double.NaN;
        int themeWidth,themeX,themeDisplay;FactoryTextStyles themeStyles;
        /** Shift light: the themed look still drives the cue stage and the warning background of the standard page. */
        void themeTick(){if(shiftCue!=null)updateShiftLight();}
        /** The standard look is back: make its next update rewrite everything it keeps in caches. */
        void themeRestored(){lastText=null;lastValue=Integer.MIN_VALUE;lastPointer=-1;appliedTheme=-1;displayedAxisMin=displayedAxisMax=Double.NaN;themeAxisMin=themeAxisMax=Double.NaN;restoreScaleLabels();if(shiftCue!=null)shiftStage=null;repaint();}
        void prepareEntrance(boolean selected){
            this.selected=selected;
            showLoading(selected);
            if(visualizerFace!=null){
                if(!selected)visualizerFace.stopEntrance();
                return;
            }
            if(dial==null)return;
            entrance.cancel(dial);entranceSelected=selected;entrancePending=!entrances.contains(kind);entranceStarted=false;
            if(!entrancePending)lastText=null;
            showDialData(!entrancePending);
        }
        void showDialData(boolean show){
            // Keep text in the factory init/layout path while the entrance conceals it.
            for(TextArea text:new TextArea[]{donorValue,donorUnit,voltage,voltageUnit})if(text!=null)text.set_alpha(show?255:0);
        }
        void entrance(){
            if(visualizerFace!=null){
                if(selected&&!Boolean.getBoolean("de.vw.mib.widgets.disableanimations")&&entrances.add(kind))
                    visualizerFace.startEntrance();
                return;
            }
            if(dial==null||!entranceSelected||!entrancePending)return;
            if(!entranceStarted){
                // Masters and recycled clones share the page's history; only the first painted dial consumes it.
                if(!entrances.add(kind)){entrancePending=false;lastText=null;showDialData(true);update();return;}
                entrance.firstShown(dial);entranceStarted=true;
            }
            if(entrance.settleEntrance(dial)){entrancePending=false;lastText=null;showDialData(true);update();}
            if(dial.is_performEnterAnimation())dial.set_pointerIdx(0);
        }
        @Override public void deActivate(){
            painted=-1;
            showLoading(false);
            entranceSelected=false;
            if(dial!=null)entrance.cancel(dial);
            if(visualizerFace!=null)visualizerFace.stopEntrance();
            if(signalScope!=null)signalScope.pause();
            if(shiftCue!=null)updateShiftDisplay(Double.NaN);
            super.deActivate();
        }
        TextArea title;
        private long languageRevision=-1;
        TextAreaModel titleTemplate;
        TextArea rpm;
        TextArea gearbox;
        TextArea voltage;
        TextArea status;
        TextArea voltageUnit;
        Instruments dial;de.vw.mib.widgets.DynamicImage icon;TextArea donorValue,donorUnit;
        StaticImage shiftTrack,clockFace,clockArtwork;
        AnalogClockUI clockUI;
        private long lastClockPoll=-1;
        private int lastClockSecond=-1;
        ShiftCue shiftCue;
        ShiftCue.Stage shiftStage=ShiftCue.Stage.NORMAL;
        private int shiftBackgroundPhase;
        TextArea shiftPrompt,shiftUnavailable;
        List<TextArea> shiftRedLabels;
        int shiftPosition;
        static final Color ON_WARNING_REDLINE=new Color(0xFFFFD1C2);
        StaticImageModel backgroundModel;StaticImage backgroundWidget;
        TextArea[] labels;
        TextArea[] units;
        TextArea[] tyres;
        TransformContainer tyreCar;
        TextArea[] tyreLabels;
        TextArea[] tyreUnits;
        TextArea[] tyreTargets,tyreTemperatures;
        Color tyreMeasuredColor;
        int tyreReadoutWidth;
        TextArea tyreSharedUnit;
        TextArea[] rowLabels,rowValues;
        TextArea[] levelLabels,levelValues,levelAmounts;StaticImage[] levelTracks;
        /** Launch pages: run time, status line, bar numbers and the best row. */
        TextArea launchTime,launchStatus,launchStart,launchEnd,launchBestLabel,launchBest;
        StaticImage launchTrack,launchRule;Color launchStatusColor;
        private String launchNoteKey,launchNote="";private long launchNoteLanguage=-1;
        /** Engine readiness line below the temperature rows. */
        TextArea engineStatus;Color engineColor;
        TextArea[] scaleLabels;
        /** The five scale numbers of a scalar dial, placed on the theme's label radius. */
        TextArea[] dialLabels;
        int scaleRadiusXInset;
        private double displayedAxisMin=Double.NaN,displayedAxisMax=Double.NaN;

        /** Positions the scale numbers around the dial centre and applies the Show values option. */
        void placeScaleLabels(){if(dial!=null)placeScaleLabels(dial.get_x(),dial.get_y()+dial.get_height()/2,dial.get_height());}
        void placeScaleLabels(int dialX,int centerY,int size){
            if(dialLabels==null)return;
            float centerX=dialX+size/2f,radius=DialStyles.labelRadius(ThemeRegistry.gauge(kind),size),radiusX=Math.max(0,DialStyles.labelRadiusX(ThemeRegistry.gauge(kind),size)-scaleRadiusXInset);int dy=Math.round(DialStyles.labelDy(ThemeRegistry.gauge(kind),size));boolean show=TileThemeSettings.showValues();
            for(int i=0;i<dialLabels.length;i++){
                double angle=Math.toRadians(135+270*(i*4)/16.0);
                dialLabels[i].set_x(Math.round(centerX+radiusX*(float)Math.cos(angle))-dialLabels[i].get_width()/2);dialLabels[i].set_y(Math.round(centerY+radius*(float)Math.sin(angle))-22+dy);
                dialLabels[i].set_visible(show);
            }
        }

        /**
         * The standard look is back: the scale numbers the face mode wrote return to the axis of the standard page now, not at its
         * next axis change. The fixed scales (boost, power) get their own numbers back; the vehicle dials are written from their
         * reading. Each of the five writes is guarded on its own: a number that refuses is logged once and does not stop the rest of
         * the restore. displayedAxis* is set to the restored axis whether or not every write worked, so the standard path does not
         * repeat a failed write, unguarded, on every tick.
         */
        private void restoreScaleLabels(){
            if(dialLabels==null)return;
            if(kind==7||kind==9){
                for(int i=0;i<dialLabels.length;i++){
                    try{dialLabels[i].set_text(initialScaleLabel(kind,i));}
                    catch(Throwable failure){TileFailures.check(failure);TileFailures.once("restore scale "+kind+"/"+i,"tile theme could not restore a scale number",failure);}
                }
            }else if(kind==1||kind>=VehicleReadings.SOC){
                VehicleReadings.Dial reading=null;
                try{reading=VehicleReadings.dial(LiveTileSource.dialFeed,kind,TileThemeSettings.powerInHorsepower());}
                catch(Throwable failure){TileFailures.check(failure);TileFailures.once("restore scale "+kind,"tile theme could not read the axis for the scale numbers",failure);}
                if(reading!=null){
                    displayedAxisMin=reading.axisMin;
                    displayedAxisMax=reading.axisMax;
                    for(int i=0;i<dialLabels.length;i++){
                        try{dialLabels[i].set_text(scaleLabelText(reading,i));}
                        catch(Throwable failure){TileFailures.check(failure);TileFailures.once("restore scale "+kind+"/"+i,"tile theme could not restore a scale number",failure);}
                    }
                }
            }
        }

        private void updateScaleLabels(VehicleReadings.Dial reading){
            updateScaleLabels(reading.axisMin,reading.axisMax);
        }

        private void updateScaleLabels(double minimum,double maximum){
            if(dialLabels==null||(displayedAxisMin==minimum&&displayedAxisMax==maximum))return;
            displayedAxisMin=minimum;
            displayedAxisMax=maximum;
            for(int i=0;i<dialLabels.length;i++){
                double value=minimum+(maximum-minimum)*i/(dialLabels.length-1);
                if(kind==VehicleReadings.ENGINE_SPEED)value/=1000; // Tachometer scale is labelled in thousands of RPM.
                if(kind==9||kind==VehicleReadings.RSI_POWER)value=Math.round(value);
                dialLabels[i].set_text(PerformanceValues.scaleLabel(value));
            }
        }

        private String scaleLabelText(VehicleReadings.Dial reading,int i){
            double value=reading.axisMin+(reading.axisMax-reading.axisMin)*i/(dialLabels.length-1);
            if(kind==VehicleReadings.ENGINE_SPEED)value/=1000; // Tachometer scale is labelled in thousands of RPM.
            if(kind==9||kind==VehicleReadings.RSI_POWER)value=Math.round(value);
            return PerformanceValues.scaleLabel(value);
        }
        /** Set by the hosting tile: it shows page dots (more than one visible page). True (the column is reserved) until the tile says otherwise. */
        volatile boolean pageDots = true;
        volatile long painted = -1L;
        long appliedTheme=-1;
        int appliedIndicatorColor=Integer.MIN_VALUE;

        private PerformanceItem() {
        }

        /** The native header can change bounds after initialization; keep one full blank line below it. */
        void layoutText(){
            int top=Math.max(145,title.get_y()+title.get_height()+44);
            if(levelLabels!=null)for(int i=0;i<levelLabels.length;i++){
                int y=top+i*levelPitch();
                levelLabels[i].set_y(y);
                levelValues[i].set_y(y);
                levelTracks[i].set_y(y+levelTrackOffset());
                if(levelAmounts!=null)levelAmounts[i].set_y(y+92);
            }
            if(engineStatus!=null)engineStatus.set_y(engineStatusY(top));
            if(launchTime!=null)placeLaunch(top);
            if (tyreCar != null) {
                int carTop = (get_height() - TYRE_CAR_HEIGHT) / 2 - TYRE_CAR_PADDING_OFFSET;
                tyreCar.set_y(carTop);
                tyreCar.set_height(TYRE_CAR_HEIGHT);
                int unitY = get_height() - 90;
                int centerX = tyreCar.get_x() + TYRE_CAR_WIDTH / 2;
                tyreSharedUnit.set_y(unitY);
                tyreSharedUnit.set_x(centerX - 60 + tyreLeanOffset(themeDisplay, unitY + 22 - carTop - TYRE_CAR_PIVOT_Y));
                for (int i = 0; i < tyres.length; i++) {
                    int axleY = carTop + tyreAxle(i);
                    tyres[i].set_y(axleY - 25);
                    tyreTargets[i].set_y(axleY - 25);
                    tyreUnits[i].set_y(axleY + 21);
                }
            }
            if(tyreLabels!=null){
                int pitch=Math.min(80,Math.max(1,(get_height()-top-104)/3));
                for(int i=0;i<tyreLabels.length;i++){
                    int delta=top+i*pitch-tyreLabels[i].get_y();
                    tyreLabels[i].set_y(tyreLabels[i].get_y()+delta);
                    tyres[i].set_y(tyres[i].get_y()+delta);tyreUnits[i].set_y(tyreUnits[i].get_y()+delta);
                    tyreTargets[i].set_y(tyres[i].get_y());
                }
            }
            if(rowLabels!=null){
                int pitch=Math.min(80,Math.max(1,(get_height()-top-80)/3));
                for(int i=0;i<rowLabels.length;i++){
                    int delta=top+i*pitch-rowLabels[i].get_y();
                    rowLabels[i].set_y(rowLabels[i].get_y()+delta);rowValues[i].set_y(rowValues[i].get_y()+delta);
                }
            }
        }

        void applyTheme(){
            long revision=TileThemeSettings.revision();
            int indicatorColor=DialStyles.indicatorColor(TileThemeSettings.needle());
            if(appliedTheme==revision&&appliedIndicatorColor==indicatorColor)return;
            appliedTheme=revision;appliedIndicatorColor=indicatorColor;
            if(shiftCue!=null)refreshShiftBackground();
            else if(backgroundModel!=null&&backgroundWidget!=null){backgroundWidget.set_image(backgroundModel.get_image());backgroundWidget.set_color(backgroundModel.get_color());backgroundWidget.set_colorEnabled(backgroundModel.is_colorEnabled());backgroundWidget.repaint();}
            if(clockUI!=null){
                Image artwork=TileIcons.dialFace(TileThemeSettings.dialFace());
                clockArtwork.set_image(artwork==null?new Image():artwork);
                clockArtwork.set_visible(artwork!=null);
                clockArtwork.repaint();
                updateClock();clockFace.repaint();
            }
            if(dial!=null){
                PerformancePage.styleInstrument(dial);placeScaleLabels();
                String iconUri=TileIcons.dialUri(ThemeRegistry.gauge(kind));
                if(icon!=null&&iconUri!=null){icon.set_imageResource(new org.dsi.ifc.global.ResourceLocator(0,iconUri));icon.repaint();}
            }
        }

        /** Scalar dial: the theme pointer rotates to fraction (0..1); no reading parks it at the minimum. */
        private void scalar(double fraction){
            dial.set_pointerIdx(0);
            dial.set_value(Double.isFinite(fraction)?(int)Math.round(Math.max(0,Math.min(1,fraction))*1000):0);
        }

        /** The compass ring carries N on the card: it must turn against the heading so N stays at true north (heading 90 => ring at -90 = 270). Dial value is 0..1000 for 0..360 degrees. */
        static int compassRingValue(int headingDialValue){return Math.max(0,Math.min(1000,1000-headingDialValue));}

        private String lastText;private int lastValue=Integer.MIN_VALUE,lastAngle,lastPointer=-1;
        private long lastVehicleReading=-1;
        /** Update the visible readings only when the presentation changes. */
        void updateReadings() {
            if(TileTheme.fast(this))return;
            if(visualizer(kind)){repaint();return;}
            if(pictureFrame!=null){pictureFrame.update();return;}
            if(signalScope!=null){
                signalScope.tick(LiveTileSource.dialFeed,TileThemeSettings.scopeSignal(true),TileThemeSettings.scopeSignal(false),
                    TileThemeSettings.SCOPE_WINDOWS[TileThemeSettings.scopeWindow()],System.nanoTime()/1000000);
                return;
            }
            if(dial!=null&&entrancePending)return;
            if(kind==ANALOG_CLOCK){updateClock();return;}
            if(kind==VehicleReadings.SHIFT_LIGHT){updateShiftLight();return;}
            if(kind==1||kind>=13){updateVehicle();return;}
            if(kind<7){updateFixedReadings();return;}
            boolean horsepower=kind==9&&TileThemeSettings.powerInHorsepower();
            DialTileReadings reading=DialTileReadings.read(LiveTileSource.dialFeed,kind,true,horsepower);
            if(kind==9)updateScaleLabels(0,DialTileReadings.powerAxisMax(horsepower));
            String unit=reading.unit.equals("degree")?"°":reading.unit;
            int value=0,angle=0,pointer=0;
            if(kind==8){value=reading.valid?reading.dialValue(kind):0;angle=(int)Math.round(reading.angle);}
            else if(kind!=10){boolean usable=reading.valid&&(kind!=11||reading.value>=-800&&reading.value<=800);pointer=usable?0:1;value=usable?(kind==12?compassRingValue(reading.dialValue(kind)):reading.dialValue(kind)):lastValue;}
            boolean changed=!reading.text.equals(lastText)||!unit.equals(donorUnit.get_text())||value!=lastValue||angle!=lastAngle||pointer!=lastPointer;
            if(!changed)return;
            lastText=reading.text;lastValue=value;lastAngle=angle;lastPointer=pointer;
            donorValue.set_text(reading.text);donorUnit.set_text(unit);
            if(kind==8){dial.set_value(value);dial.set_valueAngle(angle);}
            else if(kind!=10){dial.set_pointerIdx(pointer);if(pointer==0)dial.set_value(value);}
            repaint();
        }

        private void updateClock(){
            long now=System.nanoTime()/1000000;
            if(lastClockPoll<0||now-lastClockPoll>=1000){
                lastClockPoll=now;
                lastClockSecond=NavTileGuidance.carClockSecond();
            }
            if(clockUI.update(lastClockSecond,ShiftLightTheme.accentColor()))clockFace.repaint();
        }

        private void updateShiftLight(){
            Map<?,?> feed=LiveTileSource.dialFeed;
            VehicleReadings.Dial rpm=VehicleReadings.dial(feed,VehicleReadings.ENGINE_SPEED);
            updateShiftDisplay(rpm.valid?rpm.value:Double.NaN);
            VehicleReadings.Dial speed=VehicleReadings.dial(feed,TileThemeSettings.shiftSpeedKind());
            if(!speed.text.equals(donorValue.get_text()))donorValue.set_text(speed.text);
            if(!speed.unit.equals(donorUnit.get_text()))donorUnit.set_text(speed.unit);
        }

        private void refreshShiftBackground(){
            ShiftLightTheme.applyBackground(backgroundWidget,backgroundModel,shiftPosition,shiftBackgroundPhase);
        }

        private void updateShiftDisplay(double rpm){
            long now=System.nanoTime();
            ShiftCue.Stage next=shiftCue.update(rpm,now);
            boolean warning=next!=ShiftCue.Stage.NORMAL;
            boolean red=next==ShiftCue.Stage.RED;
            if(next!=shiftStage){
                shiftStage=next;
                shiftPrompt.set_visible(red);
                for(TextArea label:shiftRedLabels)label.set_colorForeground(warning?ON_WARNING_REDLINE:Color.RED);
            }
            int phase=red&&!shiftCue.redBright(now)?ShiftLightTheme.DIM_RED:next.ordinal();
            if(phase!=shiftBackgroundPhase){
                shiftBackgroundPhase=phase;
                refreshShiftBackground();
            }
            shiftUnavailable.set_visible(!Double.isFinite(rpm)&&!themeHidden);
            int accent=warning?0:ShiftLightTheme.accentColor();
            if(((ShiftLightUI)shiftTrack.getUI()).update(rpm,warning,accent))shiftTrack.repaint();
        }

        private int levelPitch(){return kind==TEMPERATURE_SUMMARY?112:140;}
        private int levelTrackOffset(){return kind==TEMPERATURE_SUMMARY?38:42;}
        private int engineStatusY(int top){return top+3*levelPitch()-24;}

        private void showLevelRow(int row,boolean visible){
            levelLabels[row].set_visible(visible);
            levelValues[row].set_visible(visible);
            levelTracks[row].set_visible(visible);
        }

        private void updateLevel(int row,String reading,double fraction,int accent){
            if(!reading.equals(levelValues[row].get_text()))levelValues[row].set_text(reading);
            StaticImage track=levelTracks[row];
            if(((ShiftLightUI)track.getUI()).updateLevel(fraction,accent))track.repaint();
        }

        /** The status line of a launch page, rebuilt only when its key or the language changes. Only the "below" line is a message format. */
        private String launchNote(LaunchTimer timer){
            String noteKey=timer.noteKey();
            long language=HmiLanguage.revision();
            if(language!=launchNoteLanguage||!java.util.Objects.equals(noteKey,launchNoteKey)){
                launchNoteLanguage=language;launchNoteKey=noteKey;
                String text;
                if(noteKey==null)text="";
                else if(!"tile.launch.below".equals(noteKey))text=TileText.text(noteKey);
                else try{text=TileText.format(noteKey,timer.noteArgument());}catch(IllegalArgumentException malformed){text=TileText.text(noteKey);}
                launchNote=text;
            }
            return launchNote;
        }

        /** Gives the latest speed to the timer of this launch page and returns it; the standard and the themed look both read the timer. */
        LaunchTimer advanceLaunch(){
            Map<?,?> feed=LiveTileSource.dialFeed;
            long now=System.nanoTime()/1000000;
            int speedKind=TileThemeSettings.launchSpeedKind();
            double speed=VehicleReadings.speedKmh(feed,speedKind);
            // At the 1 Hz fallback refresh the start and finish cannot be timed honestly, so the page shows no data.
            boolean valid=Double.isFinite(speed)&&!FastRefresh.disabled();
            LaunchTimer timer=LaunchTimer.forPage(kind,speedKind);
            timer.update(now,valid,valid?speed:0,valid?VehicleReadings.speedSampleMs(feed,speedKind,now):now,VehicleReadings.reverseGear(feed),
                FastRefresh.disabled()?LaunchTimer.SLOW_GAP_MS:LaunchTimer.GAP_MS);
            return timer;
        }

        /** Launch pages: the run time, the state, a bar that fills with the speed between the segment ends and the session best. */
        private void updateLaunch(){
            LaunchTimer timer=advanceLaunch();
            int tenths=timer.tenths(),best=timer.bestTenths(),accent=ShiftLightTheme.accentColor();
            double progress=timer.progress();
            boolean record=timer.record();
            String time=tenths<0?"--":LaunchTimer.format(tenths)+" s",bestText=best<0?"--":LaunchTimer.format(best)+" s";
            String note=launchNote(timer);
            String key=time+"|"+note+"|"+bestText+"|"+ShiftLightUI.filledFraction(progress)+"|"+record+"|"+accent;
            if(key.equals(lastText))return;
            lastText=key;
            launchTime.set_text(time);
            launchStatus.set_text(note);
            Color color=record?new Color(accent):launchStatusColor;
            if(color!=null)launchStatus.set_colorForeground(color);
            launchBest.set_text(bestText);
            ((ShiftLightUI)launchTrack.getUI()).updateLevel(progress,accent);
            launchTrack.repaint();
            repaint();
        }

        /** Rows of a launch page below the title, as offsets from the first text row: time, status, bar, bar numbers, rule, best. */
        void placeLaunch(int top){
            launchTime.set_y(top-74);
            launchStatus.set_y(top+88);
            launchTrack.set_y(top+112);
            launchStart.set_y(top+163);launchEnd.set_y(top+163);
            launchRule.set_y(top+198);
            launchBestLabel.set_y(top+245);launchBest.set_y(top+245);
        }

        /** Energy/yaw dials (13-15) and text pages (16-18) from VehicleReadings; invalid parks the needle and shows --. */
        void updateVehicle() {
            if(kind==TEMPERATURE_SUMMARY){
                int accent=ShiftLightTheme.accentColor();
                String unit=values.temperatureUnit();
                for(int i=0;i<TEMPERATURE_SIGNALS.length;i++){
                    String signal=TEMPERATURE_SIGNALS[i];
                    String reading=values.temperature(signal);
                    updateLevel(i,"--".equals(reading)?reading:reading+" "+unit,
                        PerformanceValues.temperatureFraction(reading,values.temperatureRange(signal)),accent);
                }
                int engine=PerformanceValues.engineState(values.temperature(TEMPERATURE_SIGNALS[1]),unit);
                String line=engine<0?"":TileText.text(ENGINE_STATE_LABELS[engine]);
                if(!line.equals(engineStatus.get_text()))engineStatus.set_text(line);
                // Only "Engine ready" takes the theme accent, the other states keep the text colour.
                Color lineColor=engine==2?new Color(accent):engineColor;
                if(lineColor!=null&&!lineColor.equals(engineStatus.get_colorForeground()))engineStatus.set_colorForeground(lineColor);
                return;
            }
            if(kind==VehicleReadings.FUEL){
                Double[] levels={VehicleReadings.percentage(LiveTileSource.dialFeed,"fuel"),VehicleReadings.percentage(LiveTileSource.dialFeed,"soc")};
                String[] amounts={VehicleReadings.remaining(LiveTileSource.dialFeed,0),VehicleReadings.remaining(LiveTileSource.dialFeed,1)};
                int accent=ShiftLightTheme.accentColor();
                String key=levels[0]+"|"+levels[1]+"|"+amounts[0]+"|"+amounts[1]+"|"+accent;
                if(key.equals(lastText))return;lastText=key;
                for(int i=0;i<2;i++){
                    Double level=levels[i];
                    boolean hasAmount=!"--".equals(amounts[i]);
                    showLevelRow(i,i==0||level!=null||hasAmount);
                    levelAmounts[i].set_text(hasAmount?amounts[i]:"");
                    levelAmounts[i].set_visible(hasAmount);
                    updateLevel(i,level==null?"--":Math.round(level)+" %",level==null?Double.NaN:level/100,accent);
                }
                repaint();return;
            }
            if(LaunchTimer.page(kind)){updateLaunch();return;}
            if(ThemeRegistry.gauge(kind)==null){
                VehicleReadings.Text text=VehicleReadings.text(LiveTileSource.dialFeed,kind,(key,english)->HmiLanguage.text(TileText.MODULE,key,english));
                StringBuilder key=new StringBuilder();for(String[] row:text.rows)key.append(row[0]).append('=').append(row[1]).append('|');
                if(key.toString().equals(lastText))return;lastText=key.toString();
                for(int i=0;i<rowLabels.length;i++){
                    boolean has=i<text.rows.size();
                    rowLabels[i].set_text(has?text.rows.get(i)[0]:"");rowValues[i].set_text(has?text.rows.get(i)[1]:"");
                }
                repaint();return;
            }
            VehicleReadings.Dial reading=VehicleReadings.dial(LiveTileSource.dialFeed,kind,
                kind==VehicleReadings.RSI_POWER&&TileThemeSettings.powerInHorsepower());
            long now=System.nanoTime()/1000000;
            if(reading.valid)lastVehicleReading=now;
            else if(lastVehicleReading>=0&&now-lastVehicleReading<3000&&TileStartup.waiting(LiveTileSource.dialFeed,primarySignals()))return;
            updateScaleLabels(reading);
            int value=reading.valid?reading.fraction:lastValue,pointer=reading.valid?0:1;
            String unit=reading.valid?reading.unit:"";
            if("Normalized".equals(unit))unit=TileText.text("tile.vehicle.normalized");
            else if("Norm. sample".equals(unit))unit=TileText.text("tile.vehicle.normalizedSample");
            boolean unitChanged=!unit.equals(donorUnit.get_text());
            if(reading.text.equals(lastText)&&value==lastValue&&pointer==lastPointer&&
               !unitChanged)return;
            if(unitChanged&&(kind==VehicleReadings.TORQUE||kind==VehicleReadings.CAR_TORQUE)&&dial.getUI() instanceof VectorInstrumentsUI){
                double[] extrema=GaugeExtrema.fractions(LiveTileSource.dialFeed,"drive_torque");
                ((VectorInstrumentsUI)dial.getUI()).setExtrema(extrema[0],extrema[1]);
            }
            lastText=reading.text;lastValue=value;lastPointer=pointer;
            donorValue.set_text(reading.text);donorUnit.set_text(unit);
            dial.set_pointerIdx(pointer);if(pointer==0)dial.set_value(value);
            repaint();
        }

        void update() {
            FactoryTextStyles.syncHeader(this.title,this.titleTemplate);
            this.title.set_alignmentHorizontal(0);
            if(languageRevision!=HmiLanguage.revision()){
                languageRevision=HmiLanguage.revision();
                title.set_text(PerformancePage.title(kind));
                if(levelLabels!=null){
                    String[] keys=kind==TEMPERATURE_SUMMARY?TEMPERATURE_ROW_LABELS:FUEL_ROW_LABELS;
                    for(int i=0;i<keys.length;i++)levelLabels[i].set_text(TileText.text(keys[i]));
                }
                if(launchBestLabel!=null)launchBestLabel.set_text(TileText.text("tile.launch.best"));
                if(tyreLabels!=null)for(int i=0;i<tyreLabels.length;i++)tyreLabels[i].set_text(tyrePosition(i));
                if(labels!=null){
                    labels[0].set_text(TileText.text("tile.powerMeter"));
                    labels[1].set_text(TileText.text("tile.gearboxTemperature"));
                    labels[2].set_text(PerformancePage.title(1));
                }
                lastText=null;
            }
            layoutText();
            applyTheme();
            if(TileTheme.update(this))return;
            if(isLoading()||visualizer(kind))return;
            if(pictureFrame!=null){pictureFrame.update();return;}
            if(hmiMonitor!=null){hmiMonitor.update();return;}
            if(signalScope!=null)return;
            updateExtrema();
            if(dial!=null&&entrancePending){showDialData(false);return;}
            updateReadings();
            if(kind>=7&&kind<13)lastText=null;
        }

        void updateExtrema(){
            if(dial!=null&&dial.getUI() instanceof VectorInstrumentsUI){
                double[] extrema=VehicleReadings.drivingDial(kind)?VehicleReadings.drivingExtrema(LiveTileSource.dialFeed,kind):
                    GaugeExtrema.fractions(LiveTileSource.dialFeed,ThemeRegistry.gauge(kind));
                if(((VectorInstrumentsUI)dial.getUI()).setExtrema(extrema[0],extrema[1]))dial.repaint();
            }
        }

        private void updateFixedReadings(){
            if (this.rpm != null) {
                this.rpm.set_text(PerformancePage.values.power());
            }
            if (this.gearbox != null) {
                this.gearbox.set_text(PerformancePage.values.gearbox);
            }
            if (this.voltage != null) {
                this.voltage.set_text(PerformancePage.values.voltage);
            }
            if (this.labels != null) {
                String[] stringArray2 = new String[]{PerformancePage.values.powerUnit(), PerformancePage.values.gearboxUnit, PerformancePage.values.voltageUnit};
                for (int i = 0; i < 3; ++i) {
                    this.units[i].set_text(stringArray2[i]);
                }
            }
            if (this.kind >= 3 && this.kind <= 5) {
                String signal=signals.iterator().next();
                String reading=values.temperature(signal);
                this.voltage.set_text(reading);
                this.voltageUnit.set_text(values.temperatureUnit());
                double[] range=values.temperatureRange(signal);
                this.scalar(PerformanceValues.temperatureFraction(reading,range));
                if (this.scaleLabels != null) {
                    for (int i = 0; i < 5; ++i) {
                        this.scaleLabels[i].set_text(PerformanceValues.scaleLabel(range[0]+(range[1]-range[0])*i/4));
                    }
                }
            }
            if (kind == 2) updateTyrePressures();
            if (this.voltageUnit != null && this.kind < 3) {
                this.voltageUnit.set_text(PerformancePage.values.voltageUnit);
            }
            String note=this.kind == 2 ? PerformancePage.values.tyresStatus : PerformancePage.values.status;
            this.status.set_text("Data unavailable".equals(note)?"":note);
        }

        private void updateTyrePressures() {
            String commonUnit = tyreSharedUnit == null ? "" : values.commonTyrePressureUnit();
            if (tyreSharedUnit != null) tyreSharedUnit.set_text(commonUnit);
            int widestPair = 1;
            for (int i = 0; i < tyres.length; i++) {
                String measured = values.tyre(i);
                String target = values.tyreTarget(i);
                boolean hasTarget = !"--".equals(target);
                tyres[i].set_text(measured);
                tyres[i].set_colorForeground(values.tyrePressureWarning(i) ? Color.ORANGE : tyreMeasuredColor);
                // Show an absent required pressure explicitly; do not imply that a measured wheel has a valid target.
                tyreTargets[i].set_text("/ " + target);
                widestPair = Math.max(widestPair, pressureTextWidth(measured + " / " + target));
                String measuredUnit = "--".equals(measured) ? "" : values.tyreUnit(i);
                String targetUnit = hasTarget ? values.tyreTargetUnit(i) : "";
                String wheelUnit = measuredUnit.isEmpty() ? targetUnit
                    : targetUnit.isEmpty() || measuredUnit.equals(targetUnit) ? measuredUnit
                    : measuredUnit + " / " + targetUnit;
                String unit = commonUnit.isEmpty() ? wheelUnit : "";
                String temperature = values.tyreTemperature(i);
                if (tyreTemperatures != null) {
                    tyreTemperatures[i].set_text(temperature);
                    tyreTemperatures[i].set_visible(!temperature.isEmpty());
                    tyreTemperatures[i].set_y(tyreUnits[i].get_y() + (unit.isEmpty() ? 0 : 32));
                } else if (!temperature.isEmpty()) {
                    unit = unit.isEmpty() ? temperature : unit + "    " + temperature;
                }
                tyreUnits[i].set_text(unit);
            }
            // Keep all four readouts the same size, including long kPa pairs.
            int size = Math.max(16, Math.min(34, tyreReadoutWidth * 100 / widestPair));
            for (int i = 0; i < tyres.length; i++) {
                layoutPressurePair(i,size);
            }
        }

        private void layoutPressurePair(int index,int size) {
            TextArea measured = tyres[index];
            TextArea target = tyreTargets[index];
            de.vw.mib.graphics.font.FontAttribs font = measured.get_font();
            if (font != null && font.getSize() != size) {
                font = new de.vw.mib.graphics.font.FontAttribs(font.getName(), size, font.getStyle());
                measured.set_font(font);
                target.set_font(font);
            }
            int x = tyreCar == null ? tyreLabels[index].get_x() : tyreUnits[index].get_x();
            boolean paired = target.get_text().length() > 0;
            measured.set_x(x);
            measured.set_alignmentHorizontal(paired ? 2 : tyreCar == null ? 0 : 1);
            target.set_visible(paired);
            if (paired) {
                int measuredWidth = (pressureTextWidth(measured.get_text()) * size + 99) / 100;
                int targetWidth = (pressureTextWidth(target.get_text()) * size + 99) / 100;
                int gap = Math.max(2, size / 4);
                int padding = Math.max(0, (tyreReadoutWidth - measuredWidth - gap - targetWidth) / 2);
                int split = measuredWidth + (tyreCar == null ? 0 : padding);
                measured.set_width(split);
                target.set_x(x + split + gap);
                target.set_width(tyreReadoutWidth - split - gap);
            } else {
                measured.set_width(tyreReadoutWidth);
            }
        }

        /** Conservative width in hundredths of the Skin2 font size. */
        private static int pressureTextWidth(String text) {
            int width = 0;
            for (int i = 0; i < text.length(); i++) {
                switch (text.charAt(i)) {
                    case ' ': case '.': width += 30; break;
                    case '/': case '-': width += 51; break;
                    default: width += 66;
                }
            }
            return width;
        }
    }
}
