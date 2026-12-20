package moi3.performance;

import de.vw.mib.app.*;
import de.vw.mib.app.framework.AppDefinition;
import de.vw.mib.app.internal.AppSystemServices;
import de.vw.mib.datapool.ModelDatapoolObserver;
import de.vw.mib.graphics.font.FontAttribs;
import de.vw.mib.hmi.internal.CommonHmiServices;
import de.vw.mib.skin.SkinClassLoader;
import de.vw.mib.sm.internal.StatemachineServices;
import de.vw.mib.sm.MainStatemachineContext;
import de.vw.mib.desktop.view.MainViewMetaInfo;
import de.vw.mib.viewmanager.internal.ViewHandler;
import de.vw.mib.animation.control.AnimatedPropertiesAccessor;
import de.vw.mib.event.*;
import de.vw.mib.widgets.*;
import de.vw.mib.widgets.controller.*;
import de.vw.mib.widgets.event.PropertyChangedListener;
import de.vw.mib.widgets.interfaces.*;
import de.vw.mib.widgets.models.*;
import de.vw.mib.widgets.params.*;
import de.vw.mib.widgets.ui.*;
import de.vw.mib.cio.*;
import de.vw.mib.cio.framework.*;
import com.lge.mib3oi.dsi.base.ServiceManager;
import static generated.de.vw.mib.asl.internal.system.ASLSystemPropertyManager.APPROXIMATED;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Framework-owned tile: construct in setup, recursive widget lifecycle, LUT-owned clones. */
public final class NativePerformanceGate implements AppUIGate {
    private final AppDefinition definition;
    private final AppSystemServices system;
    private final CommonHmiServices common;
    private final int slot;private final NativeTileSpec spec;
    private final String name;
    private final boolean photoTile;
    private static final int[] PHOTO_SWIPE_PAGES={0,1,2};
    private AppLifecycleService lifecycle;private AppUIService ui;
    private final Map<String,Handler> handlers=new ConcurrentHashMap<String,Handler>();
    private volatile Handler handler;
    private volatile String viewName;
    private MainViewMetaInfo meta;
    private boolean granted,entered,covered;private long revision;
    private volatile boolean entryFailed;
    private boolean recoveryAttempted;
    private final Set<Integer> entrances=new HashSet<Integer>();
    private final Map<Integer,TileStartup> startup=new HashMap<Integer,TileStartup>();
    private int entrancePage=-1;
    private final MainStatemachineContext context=new MainStatemachineContext(){
        public int getStatemachineId(){return name.hashCode();}
        public AppDefinition getAppDefinition(){return definition;}
        // Original seat-cartile:smd:statemachines category/subpriority, not the full-screen extension defaults.
        public short getPriorityCategory(){return 100;}public short getSubPriority(){return 156;}public int getSequenceNumber(){return 0;}
        public void activate(){covered=false;}public void deactivate(){}
        public void covered(){covered=true;}public void uncovered(){covered=false;}
        public void handleHMIEvent(HMIEvent event){}
    };
    public NativePerformanceGate(AppDefinition app,AppSystemServices system,StatemachineServices sm,CommonHmiServices common){
        definition=app;this.system=system;this.common=common;slot=app.getAppInstanceId();spec=NativeTileSpec.forApp(app.getAppName());name="Factory"+spec.label+"_"+slot;
        photoTile="PictureFrame".equals(spec.label);
        viewName=name;
        NativePerformance.gates.put(spec.key(slot),this);
        system.getCioVisualizationRegister().registerRelayService(app,new Visualization());
    }
    public void initialize(AppLifecycleService service){lifecycle=service;service.initialized();}
    public void start(AppUIService service){ui=service;lifecycle.started(null);}
    public void ready(){}
    public void stop(){revokeVisibility("Main");NativePerformance.gates.remove(spec.key(slot),this);lifecycle.stopped();}
    public void denyVisibility(String layer){}
    public void grantVisibility(String layer){
        if(!"Main".equals(layer)||granted)return;
        granted=true;
        covered=false;
        entryFailed=false;
        recoveryAttempted=false;
        if(canEnter())queueEntry(false);
    }
    private boolean canEnter(){
        SkinClassLoader skin=common.getSkinClassLoader();
        return skin!=null&&HostedTileSkin.matchesActiveSkin(common.getConfigurationManager(),skin.getSkin());
    }
    private void queueEntry(boolean reset){
        long current=++revision;
        String requested=viewName;
        system.getEventDispatcher().invoke(()->{
            if(!granted||revision!=current||!canEnter())return;
            try{
                meta=ui.createMainViewMetaInfo(requested).setLongViewName(requested)
                    .setMainStatemachineContext(context).setResetView(reset).finish();
                entered=true; // The framework can report a failed setup after accepting this request.
                ui.enterView(meta);
                log("enter");
            }catch(RuntimeException|LinkageError failure){
                entryFailed("enter",failure);
            }
        });
    }
    private void entryFailed(String phase, Throwable failure){
        entryFailed=true;
        log(phase+" failed: "+failure);
    }
    private void leaveEntry(){
        if(entered&&meta!=null)ui.leaveView(meta);
        entered=false;
        meta=null;
    }
    public void revokeVisibility(String layer){
        if(!"Main".equals(layer)||!granted)return;
        granted=false;
        ++revision;
        try{leaveEntry();}
        catch(RuntimeException|LinkageError failure){log("leave failed: "+failure);}
        finally{entered=false;meta=null;}
        log("leave");
    }
    public ViewHandler getViewHandler(String requested){
        if(!name.equals(requested)&&!recoveryName().equals(requested))throw new IllegalArgumentException(requested);
        Handler result=handlers.computeIfAbsent(requested,Handler::new);
        if(viewName.equals(requested))handler=result;
        return result;
    }
    private String recoveryName(){return name+"_Recovery";}
    public void onBusinessComponentAvailable(String name,Object value){}public void onBusinessComponentUnavailable(String name,Object value){}
    public String onNewLanguage(String language){return language;}
    public int onNewSkin(int skin){return HostedTileSkin.supportsTiles(skin)?skin:-1;}
    public int onNewSkinmode(int mode){return mode;}
    void restore(int page){if(handler!=null)handler.restore(page);}
    void choose(int page){if(handler!=null&&handler.initialized&&handler.visiblePages.length>0){handler.restore(page);handler.saveSelection();}}
    void snapshot(Properties p,String prefix){
        p.setProperty(prefix+"tile",spec.label);
        p.setProperty(prefix+"granted",Boolean.toString(granted));p.setProperty(prefix+"entered",Boolean.toString(entered));
        if(handler==null)return;
        p.setProperty(prefix+"active",Boolean.toString(handler.active));p.setProperty(prefix+"initialized",Boolean.toString(handler.initialized));
        p.setProperty(prefix+"created",Integer.toString(handler.created));p.setProperty(prefix+"destroyed",Integer.toString(handler.destroyed));
        p.setProperty(prefix+"items",Integer.toString(handler.items.size()));
        if(handler.flow!=null){int count=handler.visiblePages.length==0?0:handler.flow.get_itemCount();
            p.setProperty(prefix+"pages",Integer.toString(count));p.setProperty(prefix+"selected",Integer.toString(count==0?-1:photoTile?0:handler.flow.get_absSelectedIndex()));p.setProperty(prefix+"width",Integer.toString(handler.flow.get_width()));
            int index=handler.flow.get_absSelectedIndex();
            if(photoTile)p.setProperty(prefix+"picture.scrollIndex",Integer.toString(index));
            if(index>=0&&index<count&&index<handler.visiblePages.length){
                p.setProperty(prefix+"master",handler.flow.getItemMaster(index).get_name());
                PerformancePage.PerformanceItem painted=null;
                for(PerformancePage.PerformanceItem item:handler.items)if(item.kind==handler.kindAt(index)&&(!photoTile||item.photoPosition==index)&&(painted==null||item.painted>painted.painted))painted=item;
                if(painted!=null){
                    p.setProperty(prefix+"title.visible",Boolean.toString(painted.title.is_visible()));
                    p.setProperty(prefix+"theme.active",Boolean.toString(painted.themeHidden));
                    p.setProperty(prefix+"theme.failed",Boolean.toString(TileTheme.failed(painted.kind)));
                    if(painted.themeHidden&&painted.theme!=null){
                        ThemeData data=painted.theme.data;
                        p.setProperty(prefix+"theme.value",data.cell(0).text);
                        p.setProperty(prefix+"theme.unit",data.cell(0).unit);
                        p.setProperty(prefix+"theme.speed",data.speedText);
                        p.setProperty(prefix+"theme.footer",data.footer);
                    }
                    p.setProperty(prefix+"startup",painted.startup.state().name());
                    p.setProperty(prefix+"loading.frame",Integer.toString(painted.loading.getActiveImageIndex()));
                    if(painted.dial!=null){p.setProperty(prefix+"sweep.seen",Boolean.toString(entrances.contains(painted.kind)));p.setProperty(prefix+"sweep.running",Boolean.toString(painted.dial.is_performEnterAnimation()));p.setProperty(prefix+"sweep.angle",Float.toString(painted.dial.getInternalAngle()));TextArea reading=painted.donorValue!=null?painted.donorValue:painted.voltage;p.setProperty(prefix+"sweep.dataVisible",Boolean.toString(reading!=null&&reading.is_visible()&&reading.get_alpha()>0));}
                    p.setProperty(prefix+"style.revision",Long.toString(painted.appliedTheme));
                    int labels=0;if(painted.dialLabels!=null)for(TextArea label:painted.dialLabels)if(label.is_visible())labels++;
                    p.setProperty(prefix+"style.labels",Integer.toString(labels));
                    if(painted.visualizerFace!=null){
                        p.setProperty(prefix+"sweep.seen",Boolean.toString(entrances.contains(painted.kind)));
                        p.setProperty(prefix+"sweep.running",Boolean.toString(painted.visualizerFace.entranceRunning()));
                    }
                    if(painted.pictureFrame!=null)painted.pictureFrame.snapshot(p,prefix);
                    if(painted.hmiMonitor!=null)painted.hmiMonitor.snapshot(p,prefix);
                    if(painted.signalScope!=null)painted.signalScope.snapshot(p,prefix);
                    de.vw.mib.graphics.image.Image image=painted.backgroundWidget.get_image();
                    p.setProperty(prefix+"style.background",image==null?"null":image.isEmpty()?"empty":image.toString());
                    TextArea first=painted.rowLabels!=null?painted.rowLabels[0]:painted.tyreLabels!=null?painted.tyreLabels[0]:null;
                    if(first!=null)p.setProperty(prefix+"style.titleGap",Integer.toString(first.get_y()-painted.title.get_y()-painted.title.get_height()));
                }
            }}
    }
    private void prepareEntrance(boolean active){
        if(handler==null||handler.flow==null)return;
        int page=active&&handler.visiblePages.length>0?handler.flow.get_absSelectedIndex():-1;
        if(page==entrancePage)return;entrancePage=page;
        for(PerformancePage.PerformanceItem item:handler.items)item.prepareEntrance(page>=0&&page<handler.visiblePages.length&&
            (photoTile?item.photoPosition==page:item.kind==handler.kindAt(page)));
    }
    void refresh(){
        if(granted&&!canEnter()){
            if(handler!=null){
                prepareEntrance(false);
                PerformancePage.refreshNative(new ArrayList<PerformancePage.PerformanceItem>(handler.items),false);
            }
            return;
        }
        if(granted&&!entered&&!entryFailed){queueEntry(false);return;}
        if(granted&&!covered&&entryFailed&&!recoveryAttempted){
            // Let the framework unwind the failed lifecycle before leaving and re-entering the slot.
            recoveryAttempted=true;
            final long current=revision;
            try{
                leaveEntry();
                if(granted&&revision==current){
                    // Resetting the same name can reuse a factory handler whose setup already failed.
                    viewName=viewName.equals(name)?recoveryName():name;
                    handler=handlers.get(viewName);
                    entryFailed=false;
                    log("retrying view entry");
                    queueEntry(true);
                }
            }catch(RuntimeException|LinkageError failure){log("view recovery failed: "+failure);}
            return;
        }
        if(entryFailed)return;
        if(handler==null)return;
        boolean active=granted&&handler.active&&!covered;
        if(active){handler.applyVisibility();handler.updateTitleVisibility();}
        prepareEntrance(active);
        PerformancePage.refreshNative(new ArrayList<PerformancePage.PerformanceItem>(handler.items),active&&handler.visiblePages.length>0);
    }
    private void log(String phase){System.err.println("[NATIVE PERFORMANCE] tile="+spec.label+" slot="+slot+" "+phase+(handler==null?"":" masters="+handler.visiblePages.length+" items="+handler.items.size()+" active="+handler.active));}

    private final class Visualization implements CioVisualizationService {
        private long id;
        public void load(CioIdService ids){NativePerformance.cioIds=ids;id=ids.getCioVisualizationId(spec.app,"CreateHostedApp","TileButton");}
        public void loadDone(){}
        public CioIntentVisualization getVisualization(long requested){
            if(requested!=id)return CioIntentVisualizationImpl.NOT_AVAILABLE;
            CioDictionary dictionary=(CioDictionary)ServiceManager.bundleContext.getService(ServiceManager.bundleContext.getServiceReference(CioDictionary.class.getName()));
            for(CioIntent intent:dictionary.getCioIntents("CreateHostedApp","SEATTile"))if(("SEAT-CarTile_"+slot).equals(intent.getCioIntentName())) {
                ScriptWidgetCioService s=system.getViewHandlerServices().getScriptWidgetCioService();long source=intent.getCioIntentId();
                return new CioIntentVisualizationImpl(s.getContextColors(source),s.getIcons(source),s.getIconColors(source),s.getIconGlowColors(source),spec.displayTitle(),s.getTextColors(source),s.getTextGlowColors(source));
            }
            return CioIntentVisualizationImpl.NOT_AVAILABLE;
        }
    }

    private final class Handler implements ViewHandler,WidgetCloneFactory,PropertyChangedListener {
        private final String handlerName;
        Handler(String handlerName){this.handlerName=handlerName;}
        private void reportFailure(String phase, Throwable failure){
            if(viewName.equals(handlerName))entryFailed(phase,failure);
        }
        private long hiddenPages;
        private int[] availablePages,visiblePages=new int[0];
        private PerformancePage.PerformanceItem[] masters;
        private TransformContainer dotsContainer;
        private final ModelDatapoolObserver proximityObserver=id->updateProximityVisibility();
        private boolean approximated,titlesVisible=true;
        private int photoPage;
        private StaticImage dotsTrack;
        private Scrollbar dots;
        private View view;private FlowList flow;private NativePerformanceParams params;
        private FactoryTextStyles styles;private StaticImageModel background,shiftBackground;
        private SequencedImageParams loadingParams;
        private final Set<PerformancePage.PerformanceItem> items=Collections.newSetFromMap(new IdentityHashMap<PerformancePage.PerformanceItem,Boolean>());
        private boolean active,initialized,restoring;private int width,contentWidth;private int created,destroyed;
        public String getName(){return handlerName;}public ViewModel getView(){return view;}
        public void create(){view=new View();log("create");}
        public void setup(){
            try{setupView();}
            catch(RuntimeException|LinkageError failure){reportFailure("setup",failure);throw failure;}
        }
        private void setupView(){
            if(initialized)throw new IllegalStateException("Cannot rebuild an initialized tile");
            items.clear();
            params=new NativePerformanceParams(common);
            int display=moi3.ui.TileSlots.display(slot);width=new int[]{675,637,606,606,637,765}[display];
            contentWidth=DialLayout.contentWidth(slot,width,new int[]{570,637,606,606,637,565}[display]);
            ViewParams vp=params.apply(new ViewParams(),"view");vp.width=width;
            vp.viewTypes=system.getViewHandlerServices().getViewTypes().getViewTypes("SEAT_CARINFO_VIEW",new String[]{"TileView"});
            view.init(vp,handlerName,0);view.setUI(new ViewUI());view.setController(new DefaultViewController());
            hiddenPages=TileThemeSettings.hiddenPages();
            availablePages=pages(0);
            visiblePages=pages(hiddenPages);
            TextArea title=style("title"),value=style("value"),unit=style("unit");
            // Scv__2.getInternalInt(cd,3): factory Driving-data header x by display role.
            try{
                title.set_x(((int[])params.literal("INT__ARRAY1_6X_QDBDTZMK"))[display]);
                // Match the Ambient and vehicle-control title style in the active skin.
                title.set_font((FontAttribs)params.literal("FONT_ATTRIBS_S2EZQKJF"));
                title.set_baselineOffset(-30);
                title.set_lineSpacing(41);
            }catch(ReflectiveOperationException error){throw new IllegalStateException("Factory title style unavailable",error);}
            value.set_y(0);unit.set_y(0);
            styles=new FactoryTextStyles(title,value,unit);
            StaticImageParams bp=params.apply(new StaticImageParams(),"background");bp.width=width;bp.height=500;
            int shape=TileBackgrounds.shape(display),backgroundShift=params.backgroundShift();
            bp.image=common.getSkinImagePool().getImage(TileBackgrounds.logicalImageId(2,shape,backgroundShift));
            StaticImage source=new StaticImage();source.init(bp,"FactoryPerformanceBackgroundSource",0);
            background=ClimateBackground.wrap(common.getSkinImagePool(),source,shape,backgroundShift,false);
            shiftBackground=ClimateBackground.wrap(common.getSkinImagePool(),source,shape,backgroundShift,true);
            FlowListParams fp=params.apply(new FlowListParams(),"flow");fp.width=width;fp.absSelectedIndex=visibleIndex(NativePerformance.saved(spec,slot));fp.eventSender=name;
            flow=new FlowList();flow.init(fp,"FactoryPerformancePages",0);flow.setUI(new FlowListUI());flow.setController(new DefaultFlowListController());
            loadingParams=params.apply(new SequencedImageParams(),"loading");
            loadingParams.x=(contentWidth-loadingParams.width)/2-DialLayout.itemOffset(width,contentWidth);
            loadingParams.layoutable=false;
            loadingParams.visible=false;
            // First attachment, before initialization: no eager replacement validation.
            flow.setWidgetCloneFactory(this);flow.setListItemTransfer((item,index,action)->true);
            // The factory LUT reverses masters when orderInverted is true.
            masters=new PerformancePage.PerformanceItem[availablePages.length];
            WidgetModel[] reversed=new WidgetModel[masters.length];
            for(int page=0;page<masters.length;page++){
                masters[page]=item(photoTile?PerformancePage.PICTURE_FRAME:spec.kind(availablePages[page]),page);
                reversed[masters.length-1-page]=masters[page];
            }
            updateMasters();
            flow.setChildren(reversed);
            view.setChildren(!photoTile&&availablePages.length>1?new WidgetModel[]{flow,pageDots(display)}:new WidgetModel[]{flow});
            updateIndicator();
            log("setup");
        }
        private TransformContainer pageDots(int display) {
            int count=availablePages.length;
            // Scv__0 uses 20 pixels per step and the active slot tables for the origin and angle.
            int dotsWidth=20*count;
            TransformContainerParams containerParams=params.apply(new TransformContainerParams(),"pageDotsContainer");
            try {
                containerParams.x=((int[])params.literal("INT__ARRAY1_6X_UR4Y3MZL"))[display];
                containerParams.rotationZ=((float[])params.literal("FLOAT__ARRAY1_6X_KTPP3ZPJ"))[display];
            } catch(ReflectiveOperationException error) {
                throw new IllegalStateException("Factory page indicator positions unavailable",error);
            }
            containerParams.width=dotsWidth;
            containerParams.visible=false;
            TransformContainer container=dotsContainer=new TransformContainer();
            container.init(containerParams,"ScrollBarContainer",0);
            container.setUI(new TransformContainerUI());

            StaticImageParams trackParams=params.apply(new StaticImageParams(),"pageDotsTrack");
            trackParams.width=dotsWidth;
            StaticImage track=dotsTrack=new StaticImage();
            track.init(trackParams,"Background",0);
            track.setUI(new StaticImageUI());
            StaticImage thumb=new StaticImage();
            thumb.init(params.apply(new StaticImageParams(),"pageDotsThumb"),"StaticImage",0);
            thumb.setUI(new StaticImageUI());

            ScrollbarParams dotsParams=params.apply(new ScrollbarParams(),"pageDots");
            dotsParams.width=dotsWidth;
            dotsParams.stepValues=count;
            dotsParams.adjustableWidgetRef=flow;
            dotsParams.imageBackgroundRef=track;
            dotsParams.imageScrollbarRef=thumb;
            dots=new Scrollbar();
            dots.init(dotsParams,"Scrollbar",0);
            dots.setUI(new ScrollbarUI());
            dots.setController(new DefaultScrollbarController());
            dots.setChildren(new WidgetModel[]{track,thumb});
            container.setChildren(new WidgetModel[]{dots});
            return container;
        }
        private TextArea style(String template){TextAreaParams p=params.apply(new TextAreaParams(),template);p.text="";TextArea t=new TextArea();t.init(p,"NativePerformanceStyle_"+template,0);return t;}
        private PerformancePage.PerformanceItem item(int kind,int photoPosition){
            ListItemParams p=params.apply(new ListItemParams(),"item");
            int shift=DialLayout.shift(slot)-DialLayout.itemOffset(width,contentWidth);
            int displayPosition=moi3.ui.TileSlots.display(slot);
            StaticImageModel surface=kind==VehicleReadings.SHIFT_LIGHT?shiftBackground:background;
            PerformancePage.PerformanceItem item=PerformancePage.makeNative(kind,contentWidth,500,styles,surface,shift,displayPosition,p,
                loadingParams,startup.computeIfAbsent(kind,key->new TileStartup()),
                photoTile?common.getSkinImagePool().getImageArray(23):null);
            item.pageDots=!photoTile&&visiblePages.length>1;
            item.entrances=entrances;
            item.title.set_visible(kind!=PerformancePage.PICTURE_FRAME&&titlesVisible);
            if(item.pictureFrame!=null){
                item.photoPosition=photoPosition;
                item.pictureFrame.previewOffset(() -> pictureOffset(photoPosition,photoPage));
                item.pictureFrame.proximity(approximated);
                item.pictureFrame.update();
            }
            int selected=flow.get_absSelectedIndex();
            item.prepareEntrance(selected>=0&&selected<visiblePages.length&&(photoTile?photoPosition==selected:kind==kindAt(selected)));
            // The next tile's diagonal overlaps the left viewport at label height.
            // Authored dial clearance only; preserve the factory title and hosting geometry.
            if(displayPosition==0)for(WidgetModel child:item.content.getChildren()) {
                String childName=child.get_name();
                if(child==item.dial||childName.startsWith("Performance_Dial_")||childName.startsWith("DialTile_"))child.set_x(child.get_x()-18);
            }
            // Use the same horizontal radius on both sides of every dial.
            // A smaller radius clears the slanted frame without shifting one label independently.
            item.scaleRadiusXInset=26;item.placeScaleLabels();
            item.set_name("FactoryPerformancePage_"+kind);item.setController(new DefaultListItemController());items.add(item);return item;
        }
        public WidgetCloneable createWidgetCloneable(WidgetCloneable master){
            if(!(master instanceof PerformancePage.PerformanceItem)||!items.contains(master))throw new IllegalArgumentException("Foreign tile clone master");
            PerformancePage.PerformanceItem source=(PerformancePage.PerformanceItem)master;
            created++;return item(source.kind,source.photoPosition);
        }
        public void destroyWidgetCloneable(WidgetCloneable clone){if(!items.remove(clone))throw new IllegalArgumentException("Foreign tile clone");destroyed++;}
        public void init(boolean reset){
            try{
                view.setViewEventDispatcher(ui.getViewEventDispatcher());
                view.setEsamServiceForViews(ui.getEsamServiceForViews());
                view.init();
                initialized=true;
                restore(NativePerformance.saved(spec,slot));
                log("init");
            }catch(RuntimeException|LinkageError failure){reportFailure("init",failure);throw failure;}
        }
        private void updateMasters(){
            // A fully hidden tile keeps one internal master so the cyclic list has a valid range.
            // The flow itself is invisible in that state.
            if(visiblePages.length==0)masters[0].set_availableInVariant(true);
            for(int page:visiblePages)masters[Arrays.binarySearch(availablePages,page)].set_availableInVariant(true);
            for(int index=0;index<masters.length;index++)
                if(Arrays.binarySearch(visiblePages,availablePages[index])<0&&(index!=0||visiblePages.length>0))
                    masters[index].set_availableInVariant(false);
        }
        private void updateIndicator(){
            int count=visiblePages.length;
            flow.set_visible(count>0);
            updateProximityVisibility();
            if(dots==null)return;
            if(count>1){
                dotsContainer.set_width(20*count);
                dotsTrack.set_width(20*count);
                dots.set_width(20*count);
                dots.set_stepValues(count);
            }
        }
        /** Tells every page whether this tile shows page dots (more than one visible page), so a themed page keeps the dot column clear only when needed. */
        private void markPageDots(){boolean dots=!photoTile&&visiblePages.length>1;for(PerformancePage.PerformanceItem item:items)item.pageDots=dots;}
        private void updateProximityVisibility(){
            approximated=common.getGlobalAslDatapool().getBoolean(APPROXIMATED,false);
            if(dotsContainer!=null)dotsContainer.set_visible(visiblePages.length>1&&approximated);
            for(PerformancePage.PerformanceItem item:items)if(item.pictureFrame!=null)item.pictureFrame.proximity(approximated);
            updateTitleVisibility();
        }
        private void updateTitleVisibility(){
            boolean visible=!TileThemeSettings.hideTitles()||approximated;
            if(visible==titlesVisible)return;
            titlesVisible=visible;
            for(PerformancePage.PerformanceItem item:items)item.title.set_visible(item.kind!=PerformancePage.PICTURE_FRAME&&visible);
        }
        void applyVisibility(){
            long next=TileThemeSettings.hiddenPages();
            if(next==hiddenPages)return;
            hiddenPages=next;
            int[] pages=pages(next);
            if(Arrays.equals(pages,visiblePages))return;
            restoring=true;
            try{
                visiblePages=pages;
                markPageDots();
                entrancePage=-1;
                updateMasters();
                flow.invalidateList();
                flow.validateList();
                position(NativePerformance.saved(spec,slot));
                updateIndicator();
            }finally{restoring=false;}
        }
        void restore(int page){
            if(!initialized||flow==null)return;
            restoring=true;
            try{position(page);}finally{restoring=false;}
            if(active)prepareEntrance(true);
        }
        private void position(int page){
            flow.set_absSelectedIndex(visibleIndex(page));
            flow.setTargetSelectedIndex(flow.get_selectedIndex(),0);
            if(photoTile)photoPage=flow.get_absSelectedIndex();
        }
        // Three native list items give the cyclic controller a previous and
        // next position. All three are the same saved Picture Frame page.
        private int[] pages(long hidden){
            int[] normal=spec.visiblePages(hidden);
            return photoTile&&normal.length!=0?PHOTO_SWIPE_PAGES:normal;
        }
        // Master order is inverted by the factory FlowList.
        private int pictureOffset(int position,int center){
            int offset=Math.floorMod(position-center,PHOTO_SWIPE_PAGES.length);
            return offset==0?0:offset==1?-1:1;
        }
        private int kindAt(int index){return photoTile?PerformancePage.PICTURE_FRAME:spec.kind(visiblePages[index]);}
        private int visibleIndex(int page){int index=Arrays.binarySearch(visiblePages,page);return index<0?0:index;}
        public void activate(){
            try{
                applyVisibility();
                common.getGlobalAslDatapool().registerObserver(APPROXIMATED,proximityObserver,false);
                updateProximityVisibility();
                flow.addPropertyChangedListener(this);
                view.activate();active=true;prepareEntrance(true);
                if(viewName.equals(handlerName))entryFailed=false;
                log("activate");
            }catch(RuntimeException|LinkageError failure){reportFailure("activate",failure);throw failure;}
        }
        public void deactivate(){
            common.getGlobalAslDatapool().unregisterObserver(APPROXIMATED,proximityObserver);
            active=false;prepareEntrance(false);view.deActivate();if(flow!=null)flow.removePropertyChangedListener(this);log("deactivate");
        }
        public void deinit(){view.deInit();initialized=false;log("deinit clones="+created+"/"+destroyed);}
        public void teardown(){if(flow!=null){flow.setListItemTransfer(null);flow.setWidgetCloneFactory(null);}view.setChildren(new WidgetModel[0]);items.clear();masters=null;dots=null;dotsTrack=null;dotsContainer=null;flow=null;styles=null;background=null;shiftBackground=null;params=null;loadingParams=null;log("teardown");}
        public void destroy(){items.clear();view=null;flow=null;styles=null;background=null;shiftBackground=null;params=null;handlers.remove(handlerName,this);if(handler==this)handler=null;log("destroy");}
        private void saveSelection(){
            int index=flow.get_absSelectedIndex();
            if(!photoTile&&index>=0&&index<visiblePages.length)NativePerformance.page(spec,slot,visiblePages[index]);
        }
        public void propertyChanged(WidgetModel widget,int property){
            if(!active||restoring||property!=FlowListModel.PID_ABS_SELECTED_INDEX)return;
            prepareEntrance(true);
            if(!photoTile){saveSelection();return;}
            int next=flow.get_absSelectedIndex();
            if(next>=0&&next<visiblePages.length&&next!=photoPage){
                int direction=pictureOffset(next,photoPage);
                photoPage=next;
                PictureFramePage.step(direction);
                for(PerformancePage.PerformanceItem item:items)item.pictureFrame.update();
            }
        }
        public boolean consumeEvent(HMIEvent event){if(event.isConsumed())return true;if(event.getReceiver()!=null&&event.getReceiver()!=definition)return false;return active&&view!=null&&view.consumeHMIEvent(event,"");}
        public boolean consumeEvent(TouchEvent event){return active&&view.consumeTouchEvent(event);}
        public boolean isFastAccessible(){return false;}public AnimatedPropertiesAccessor getAnimatedPropertiesAccessor(){return null;}
    }
}
