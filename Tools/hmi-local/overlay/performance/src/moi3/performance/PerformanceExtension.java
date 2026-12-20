package moi3.performance;

import moi3.i18n.HmiLanguage;

import com.lge.mib3oi.dsi.base.ServiceManager;
import de.vw.mib.cio.*;
import de.vw.mib.widgets.models.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.osgi.framework.ServiceReference;

/** Production factory-hosted custom tiles. Feature modules control picker availability. */
public final class PerformanceExtension {
    private static final Set<String> enabledTiles=installedTiles();
    private static long lastDump;
    public static void enableTile(String label){enabledTiles.add(NativeTileSpec.forLabel(label).label);}
    static boolean enabled(String label){
        return enabledTiles.contains(label);
    }
    static void applyAvailability(ContentInformationObject cio,NativeTileSpec spec,boolean supported){
        boolean available=supported&&enabled(spec.label)&&spec.hasVisiblePages();
        if(cio.isAvailable()!=available)cio.setAvailable(available);
    }
    private static Set<String> installedTiles(){
        Set<String> installed=new LinkedHashSet<String>();
        if(Boolean.getBoolean("moi3.oncar")&&!Boolean.getBoolean("moi3.oncar.enabled"))return installed;
        if(PerformanceExtension.class.getResource("all-tiles")!=null){
            for(NativeTileSpec spec:NativeTileSpec.ALL)installed.add(spec.label);
        }else{
            // The modular loader puts only accepted, enabled feature JARs on the classpath.
            addInstalled(installed,"Performance","SportDials");
            addInstalled(installed,"Electrical","Performance","Energy");
            addInstalled(installed,"Tyres","Tyres");
            addInstalled(installed,"Temperatures","Temperatures");
            addInstalled(installed,"Offroad","OffroadDials");
            addInstalled(installed,"Vehicle","Vehicle");
            addInstalled(installed,"Time","Time");
            addInstalled(installed,"Visualizer","Visualizer");
            addInstalled(installed,"PictureFrame","PictureFrame");
            addInstalled(installed,"HmiMonitor","HmiMonitor");
            addInstalled(installed,"SignalScope","SignalScope");
            addInstalled(installed,"LaunchTimer","LaunchTimer");
        }
        return installed;
    }
    private static void addInstalled(Set<String> installed,String label,String... modules){
        for(String module:modules)if(PerformanceExtension.class.getResource("/moi3/features/"+module+"Module.class")!=null){
            installed.add(label);
            return;
        }
    }
    public static int displaySlot(int slot){return moi3.ui.TileSlots.display(slot);}
    private static Object service(String name){if(ServiceManager.bundleContext==null)return null;ServiceReference ref=ServiceManager.bundleContext.getServiceReference(name);return ref==null?null:ServiceManager.bundleContext.getService(ref);}
    private static Object call(Object target,String name)throws Exception{java.lang.reflect.Method method=target.getClass().getMethod(name);method.setAccessible(true);return method.invoke(target);}
    /** Standalone simulator/combined module enables all families; split builds enable individual feature modules. */
    public static void tick()throws Exception{for(NativeTileSpec spec:NativeTileSpec.ALL)enableTile(spec.label);tickModules();}
    public static void tickModules()throws Exception{
        HmiLanguage.tick();
        CioDictionary dictionary=(CioDictionary)service(CioDictionary.class.getName());
        if(dictionary==null)return;CioIntent[] intents=dictionary.getCioIntents("CreateHostedApp","SEATTile");if(intents==null)return;
        Object desktop=service("de.vw.mib.desktop.DesktopManager");
        Object[] views=desktop==null?new Object[0]:(Object[])call(desktop,"getCurrentViews");
        PerformancePage.values=LiveTileSource.read(Boolean.getBoolean("moi3.oncar"));
        DialStyles.refreshAmbientColor();
        FactoryTextStyles.beginFrame();TileSettingsPanel.tick();PerformancePage.beginFrame(views);
        for(Object view:views)if(view instanceof WidgetModel)FactoryTextStyles.observeHeader((WidgetModel)view);
        NativePerformance.tick();PerformancePage.publishVisibility();
        if(Boolean.getBoolean("moi3.oncar")||System.currentTimeMillis()-lastDump<5000)return;
        lastDump=System.currentTimeMillis();StringBuilder dump=new StringBuilder("Factory-hosted custom tiles; vehicle-origin TileFeed only.\n");
        for(CioIntent intent:intents){
            if(intent==null)continue;dump.append(intent.getCioIntentName()).append(" id=").append(intent.getCioIntentId()).append(" available=").append(intent.isAvailable()).append('\n');
        }
        ClusterSettingsNavigation.appendSimulatorRows(dump);
        for(Object view:views)if(view instanceof WidgetModel)tree((WidgetModel)view,dump,0);
        Files.write(Paths.get(System.getProperty("moi3.local.root","")+"/tmp/performance-probe.txt"),dump.toString().getBytes(StandardCharsets.UTF_8));
    }
    private static void tree(WidgetModel widget,StringBuilder out,int depth) {
        if(depth>18)return;
        for(int i=0;i<depth;i++)out.append(' ');
        out.append(widget.get_name()).append(' ').append(widget.getClass().getSimpleName())
            .append(" visible=").append(widget.is_visible()).append(" size=").append(widget.get_width()).append('x').append(widget.get_height()).append(" x=").append(widget.get_x()).append(" absX=").append(widget.getAbsX()).append(" screenW=").append(widget.getScreen()==null?-1:widget.getScreen().get_width());
        out.append(PerformancePage.visibilityInfo(widget));
        if(widget instanceof ViewModel)out.append(" covered=").append(((ViewModel)widget).isCovered());
        if(widget instanceof FlowListModel) {
            FlowListModel flow=(FlowListModel)widget;
            out.append(" pages=").append(flow.get_itemCount()).append(" selected=").append(flow.get_absSelectedIndex())
                .append(" target=").append(flow.getTargetSelectedIndex());
        }
        if(widget instanceof TextAreaModel) {
            TextAreaModel text=(TextAreaModel)widget;
            out.append(" text=").append(text.get_text());
            de.vw.mib.graphics.font.FontAttribs font=text.get_font();
            if(font!=null)out.append(" font=").append(font.getName()).append('/').append(font.getSize()).append('/').append(font.getStyle())
                .append(" baseline=").append(text.get_baselineOffset());
        }
        out.append('\n');
        if(widget instanceof ContainerModel)for(WidgetModel child:((ContainerModel)widget).getChildren())tree(child,out,depth+1);
    }
}
