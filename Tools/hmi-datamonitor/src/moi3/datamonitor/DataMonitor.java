package moi3.datamonitor;

import com.lge.mib3oi.dsi.base.ServiceManager;
import de.vw.mib.cio.*;
import de.vw.mib.widgets.models.*;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import org.osgi.framework.ServiceReference;

/** Independent module entry. Model and all screen mutations are owned by the framework thread. */
public final class DataMonitor {
    static {TileFeed.setTorqueReader(DriveTorqueFrames::poll);}
    private static final boolean DEBUG_SCREENS=Boolean.getBoolean("moi3.datamonitor.debugScreens");
    private static final Set<String> NATIVE_SOURCE_IDS=new HashSet<>(Arrays.asList(
        "rpm","power","pressure","voltage","gearbox","fl","fr","rl","rr","tfl","tfr","trl","trr",
        "dsi.power.kw","dsi.pedal","dsi.accel.lateral","dsi.accel.longitudinal","dsi.wheelAngle",
        DrivingDynamics.SPEED,DrivingDynamics.CLUSTER_SPEED,DrivingDynamics.OVERSTEER,DrivingDynamics.UNDERSTEER));
    static {
        NATIVE_SOURCE_IDS.addAll(Arrays.asList(SignalBook.TYRE_TARGET_IDS));
        NATIVE_SOURCE_IDS.addAll(Arrays.asList(SignalBook.TYRE_STATUS_IDS));
    }
    public static boolean debugScreensEnabled(){return DEBUG_SCREENS;}
    public static boolean simulatorMonitorEnabled(){
        return !Boolean.getBoolean("moi3.oncar")&&System.getProperty("moi3.local.root")!=null;
    }
    private static MonitorScreen simulatorMonitor;

    public static de.vw.mib.widgets.Container openHostedMonitor(int width,int height,Runnable close)throws Exception {
        if(browser==null)return null;
        if(simulatorMonitorEnabled()) {
            simulatorControls();
            if(selected==live) {
                java.io.InputStream replay=DataMonitor.class.getResourceAsStream("/moi3/datamonitor/simulator-mcu-replay.tsv");
                if(replay!=null) {
                    selected=catalog.readMcuReplay(replay);
                    origin="RECORDED MCU DATA";
                }
            }
        } else if(Boolean.getBoolean("moi3.oncar")) {
            selected=live;
            origin="LIVE VEHICLE OBSERVATIONS";
        } else return null;
        browser.search("");browser.scope("MCU");
        simulatorMonitor=new MonitorScreen(width,height,close,catalog,browser);
        simulatorMonitor.update(selected,origin);
        return simulatorMonitor;
    }

    public static void closeHostedMonitor(de.vw.mib.widgets.Container screen){
        if(simulatorMonitor==screen)simulatorMonitor=null;
    }

    private static final SignalBook live=new SignalBook(),demo=new SignalBook();
    private static final VehicleSources sources=new VehicleSources(live);
    private static final TileUnits tileUnits=new TileUnits();
    private static final TyreTemperatures tyreTemperatures=new TyreTemperatures(live);
    private static final PropulsionTemperatures propulsionTemperatures=new PropulsionTemperatures(live);
    private static final RsiVehicleSources rsiVehicle=new RsiVehicleSources(live);
    private static final AudioRpmSource audioRpm=new AudioRpmSource(live);
    private static final ScreenSignals screenSignals=new ScreenSignals(live);
    private static final ScreenNavigation screenNavigation=new ScreenNavigation(live);
    private static final RsiProbe rsiProbe=new RsiProbe();
    private static volatile boolean rsiShown;
    private static final Map<ContainerModel,WeakReference<RsiProbeScreen>> probes=new WeakHashMap<ContainerModel,WeakReference<RsiProbeScreen>>();
    private static final Map<ContainerModel,WeakReference<de.vw.mib.widgets.Container>> probeButtons=new WeakHashMap<ContainerModel,WeakReference<de.vw.mib.widgets.Container>>();
    private static final Map<ContainerModel,WeakReference<MonitorScreen>> screens=new WeakHashMap<ContainerModel,WeakReference<MonitorScreen>>();
    private static final Map<ContainerModel,WeakReference<ControlPanelScreen>> panels=new WeakHashMap<ContainerModel,WeakReference<ControlPanelScreen>>();
    private static final CarStatusEntry monitorEntry=new CarStatusEntry("DataMonitor","Data monitor",3);
    private static final CarStatusEntry controlEntry=new CarStatusEntry("ExtendedControlPanel","Extended control panel",4);
    private static Runnable sidebarOverride,controlOverride;
    private static String externalOwner="";
    private static boolean externalVisible;
    private static long externalUpdated;
    private static Set<String> externalDemand=Collections.emptySet();
    /** Optional framework-thread screen integration; the live producer remains independent. */
    public static void configureMonitorEntry(String label,Runnable open){monitorEntry.label(label);sidebarOverride=open;}
    public static void configureMonitorEntry(String label,int bitmapIcon,Runnable open){monitorEntry.icon(bitmapIcon);configureMonitorEntry(label,open);}
    public static String hostedEntryStage(int slot){return (slot==3?monitorEntry:controlEntry).stage();}
    public static boolean hostedEntryActive(int slot){return (slot==3?monitorEntry:controlEntry).active();}
    public static void configureHostedEntry(int slot,String label,int bitmap,String app){
        CarStatusEntry entry=slot==3?monitorEntry:slot==4?controlEntry:null;if(entry==null)throw new IllegalArgumentException("Car screen slot");entry.hosted(app);entry.label(label);entry.icon(bitmap);
    }
    public static void openMonitor(){if(!DEBUG_SCREENS)return;clearExternal();rsiShown=false;panelShown=false;shown=true;}
    public static void openControlPanel(){if(!DEBUG_SCREENS)return;clearExternal();rsiShown=false;shown=false;panelShown=true;}
    public static void configureControlEntry(String label,Runnable open){controlEntry.label(label);controlOverride=open;}
    public static void configureControlEntry(String label,int bitmapIcon,Runnable open){controlEntry.icon(bitmapIcon);configureControlEntry(label,open);}
    private static void clearExternal(){externalOwner="";externalVisible=false;externalDemand=Collections.emptySet();}
    public static void selectExternalScreen(String owner){hideScreens();clearExternal();externalOwner=owner;}
    public static boolean externalSelected(String owner){return externalOwner.equals(owner);}
    public static void dismissExternalScreen(String owner){if(externalSelected(owner))clearExternal();}
    public static void externalScreen(String owner,boolean visible,String[] ids){if(externalSelected(owner))externalScreen(visible,ids);}
    public static void hideScreens(){rsiShown=false;panelShown=false;shown=false;}
    public static boolean screenOpen(){return shown||rsiShown||panelShown||simulatorMonitor!=null;}
    public static void externalScreen(boolean visible,String[] ids){
        externalVisible=visible;externalUpdated=System.nanoTime()/1000000;
        externalDemand=visible?new HashSet<String>(Arrays.asList(ids)):Collections.<String>emptySet();
    }
    private static volatile SetterCatalog setters;private static volatile boolean panelShown;
    private static volatile boolean shown=DEBUG_SCREENS&&Boolean.getBoolean("moi3.datamonitor.show");private static String revision="",fixtureRevision="",origin="API observations";
    private static SignalBook selected=live;
    private static volatile Catalog catalog;private static volatile Exception catalogError;private static boolean catalogLoading;
    private static CatalogSources expanded;private static MonitorBrowser browser;private static ObservationLogger logger;private static volatile boolean homeUp;
    private static SampledMcuSignals sampledMcuSignals;
    static Object service(String name){ServiceReference ref=ServiceManager.bundleContext.getServiceReference(name);return ref==null?null:ServiceManager.bundleContext.getService(ref);}
    static Object call(Object target,String name)throws Exception {Method m=target.getClass().getMethod(name);m.setAccessible(true);return m.invoke(target);}
    static Path path(String name){return Paths.get(System.getProperty("moi3.local.root","")+"/tmp/"+name);}
    /** Persistent observation directory: explicit property, else /vw on the car; none (marker-only) in the desktop simulator. */
    private static ObservationLogger newLogger() {
        String dir=System.getProperty("moi3.observation.dir");
        if(Boolean.getBoolean("moi3.oncar")) {
            Path persistent=Paths.get("/vw/"+ObservationLogger.DIRECTORY);
            return new ObservationLogger(catalog,live,persistent.resolve(ObservationLogger.MARKER),persistent.resolve(ObservationLogger.OUTPUT),persistent,null,null,null);
        }
        Path base=dir!=null?Paths.get(dir):null;
        return new ObservationLogger(catalog,live,path(ObservationLogger.MARKER),path(ObservationLogger.OUTPUT),base,path(ObservationLogger.DIRECTORY),null,null);
    }
    private static Properties properties(String name)throws Exception {
        Properties p=new Properties();if(Files.isRegularFile(path(name)))try(java.io.InputStream in=Files.newInputStream(path(name))){p.load(in);}return p;
    }
    public static void tick()throws Exception {
        TileFeed.bind(live);
        if(catalogError!=null)throw catalogError;
        if(catalog==null){if(!catalogLoading){catalogLoading=true;Thread loader=new Thread(()->{try{Catalog loaded=Catalog.embedded();if(DEBUG_SCREENS)setters=SetterCatalog.embedded();catalog=loaded;}catch(Exception error){catalogError=error;}},"DataMonitor-catalog");loader.setDaemon(true);loader.start();}sources.reconcile(TileFeed.demand());return;}
        if(expanded==null){expanded=new CatalogSources(catalog,live);sampledMcuSignals=new SampledMcuSignals(catalog,live);browser=new MonitorBrowser(catalog);logger=newLogger();System.err.println("[DATA CATALOG] Loaded "+catalog.entries.size()+" declarations");}
        if(simulatorMonitorEnabled()||DEBUG_SCREENS&&!Boolean.getBoolean("moi3.oncar"))simulatorControls();
        Object desktop=service("de.vw.mib.desktop.DesktopManager");boolean covered=false,rows=false,probeVisible=false;Set<ControlPanelScreen> updatedPanels=new HashSet<ControlPanelScreen>();
        if(simulatorMonitor!=null){
            simulatorMonitor.update(selected,origin);
            covered=true;rows=simulatorMonitor.rowsVisible()&&selected==live;
        }
        Object[] views=desktop==null?new Object[0]:(Object[])call(desktop,"getCurrentViews");
        if(DEBUG_SCREENS||monitorEntry.isHosted())monitorEntry.tick(views,()->{if(sidebarOverride!=null)sidebarOverride.run();else openMonitor();});
        if(DEBUG_SCREENS||controlEntry.isHosted())controlEntry.tick(views,()->{if(controlOverride!=null)controlOverride.run();else openControlPanel();});
        for(Object view:views) {
            if(!(view instanceof ContainerModel))continue;ContainerModel root=(ContainerModel)view;
            if(!"SEATDesktopAppLayout".equals(root.get_name()))continue;
            if(root.get_width()<1500||root.get_height()<600||root.getView()==null)continue;
            homeUp=true;
            if(!DEBUG_SCREENS)continue;
            WeakReference<MonitorScreen> ref=screens.get(root);MonitorScreen screen=ref==null?null:ref.get();
            if(screen==null) {
                screen=new MonitorScreen(root.get_width(),root.get_height(),()->shown=false,catalog,browser);
                ControlPanelScreen panel=new ControlPanelScreen(root.get_width(),root.get_height(),()->panelShown=false,setters);
                RsiProbeScreen probe=new RsiProbeScreen(root.get_width(),root.get_height(),()->rsiShown=false,rsiProbe);
                de.vw.mib.widgets.Container button=RsiProbeScreen.launcher(()->{shown=false;panelShown=false;rsiShown=true;});
                screen.set_visible(false);panel.set_visible(false);probe.set_visible(false);
                WidgetModel[] original=root.getChildren(),children=Arrays.copyOf(original,original.length+4);children[original.length]=button;children[original.length+1]=screen;children[original.length+2]=panel;children[original.length+3]=probe;
                root.setChildren(children);screen.init(root.getView());screen.activate();panel.init(root.getView());panel.activate();probe.init(root.getView());probe.activate();button.init(root.getView());button.activate();screens.put(root,new WeakReference<MonitorScreen>(screen));panels.put(root,new WeakReference<ControlPanelScreen>(panel));
                probes.put(root,new WeakReference<RsiProbeScreen>(probe));probeButtons.put(root,new WeakReference<de.vw.mib.widgets.Container>(button));
                System.err.println("[DATA MONITOR] Attached native screen to "+root.getQualifiedName());
            }
            if(screen!=null){screen.set_visible(shown);if(shown){covered=true;screen.update(selected,origin);rows|=screen.rowsVisible()&&selected==live;}}
            WeakReference<ControlPanelScreen> panelReference=panels.get(root);ControlPanelScreen panel=panelReference==null?null:panelReference.get();
            if(panel!=null){panel.set_visible(panelShown);if(panelShown){covered=true;updatedPanels.add(panel);panel.tick();}else panel.cancelQueued();}
            WeakReference<RsiProbeScreen> probeRef=probes.get(root);RsiProbeScreen probe=probeRef==null?null:probeRef.get();
            if(probe!=null){probe.set_visible(rsiShown);if(rsiShown){covered=true;probeVisible|=probe.getAbsAlpha()>0;probe.update();}}
            WeakReference<de.vw.mib.widgets.Container> buttonRef=probeButtons.get(root);de.vw.mib.widgets.Container button=buttonRef==null?null:buttonRef.get();
            if(button!=null)button.set_visible(!shown&&!panelShown&&!rsiShown);
        }
        // A replaced/detached desktop root may disappear from getCurrentViews without a Close touch.
        for(WeakReference<ControlPanelScreen> reference:panels.values()){ControlPanelScreen panel=reference.get();if(panel!=null&&!updatedPanels.contains(panel))panel.cancelQueued();}
        if(System.nanoTime()/1000000-externalUpdated>=TileFeed.LEASE_MS){externalVisible=false;externalDemand=Collections.emptySet();}
        Set<String> ids=new HashSet<String>(rows?browser.visibleIds(live):Collections.<String>emptySet());
        if(externalVisible)ids.addAll(externalDemand);
        TileFeed.monitor(covered||externalVisible,ids);
        rsiProbe.reconcile(probeVisible);
        Set<String> nativeDemand=SportSources.expand(TileFeed.demand());
        nativeDemand.retainAll(NATIVE_SOURCE_IDS);
        sources.reconcile(nativeDemand);propulsionTemperatures.reconcile(TileFeed.demand());screenSignals.reconcile(TileFeed.demand());screenNavigation.reconcile(TileFeed.demand());
        tyreTemperatures.reconcile(TileFeed.demand());rsiVehicle.reconcile(TileFeed.demand());
        tileUnits.reconcile(!TileFeed.demand().isEmpty());
        Collection<Catalog.Entry> declarations=rows?browser.visibleEntries(live):logger.window(VehicleSources.now(),covered||externalVisible,homeUp);
        List<Catalog.Entry> apiEntries=new ArrayList<>();
        for(Catalog.Entry entry:declarations)if(!"MCU".equals(entry.layer))apiEntries.add(entry);
        expanded.reconcile(apiEntries);
        sampledMcuSignals.reconcile(ids,VehicleSources.now());
        audioRpm.reconcile(ids,VehicleSources.now());
        if(!Boolean.getBoolean("moi3.oncar"))snapshot();
    }
    private static void simulatorControls()throws Exception {
        Properties p=properties("datamonitor-request.properties");String next=p.getProperty("revision","");
        if(!next.isEmpty()&&!next.equals(revision)) {
            if(DEBUG_SCREENS&&simulatorMonitor==null)shown=Boolean.parseBoolean(p.getProperty("show","true"));
            revision=next;
            String mode=p.getProperty("mode");
            if("mcu-replay".equals(mode)) {
                Path replay=path("datamonitor-mcu-replay.tsv");
                selected=new SignalBook();origin="MCU REPLAY UNAVAILABLE";
                try {
                    if(Files.size(replay)<=65536) {
                        selected=catalog.readMcuReplay(Files.newInputStream(replay));
                        origin="RECORDED MCU DATA";
                    }
                } catch(java.io.IOException error) {
                    System.err.println("[DATA MONITOR] MCU replay unavailable: "+error.getMessage());
                }
                browser.search("");browser.scope("MCU");
            } else if("demo".equals(mode)){selected=demo;origin="SIMULATED TEST INPUTS";browser.scope("Core");}
            else{selected=live;origin="SIMULATOR API (not car data)";}
            if(p.containsKey("scope"))browser.scope(p.getProperty("scope"));if(p.containsKey("query"))browser.search(p.getProperty("query"));
        }
        p=properties("datamonitor-fixture.properties");next=p.getProperty("revision","");
        if(!next.isEmpty()&&!next.equals(fixtureRevision)) {
            fixtureRevision=next;long now=VehicleSources.now();
            for(SignalBook.Signal s:demo.core())if(p.containsKey(s.id+".value")) {
                String value=p.getProperty(s.id+".value");
                demo.observe(s.id,Double.valueOf(value),p.getProperty(s.id+".unit","?"),Boolean.parseBoolean(p.getProperty(s.id+".valid","true")),
                    Boolean.parseBoolean(p.getProperty(s.id+".supported","true")),"SIMULATED validity",now);
            }
        }
    }
    private static void snapshot()throws Exception {
        StringBuilder out=new StringBuilder("origin="+origin+" shown="+shown+" panelShown="+panelShown+" catalog="+catalog.entries.size()+" scope="+browser.scope()+" matches="+browser.total(selected)+" query="+browser.query()+" coreDemand="+new TreeSet<String>(TileFeed.demand())+" catalogueSources="+expanded.activeCount()+"\n");long now=VehicleSources.now();
        for(SignalBook.Signal s:selected.core())out.append(s.id).append(" state=").append(s.state(now)).append(" raw=").append(s.raw)
            .append(" count=").append(s.count).append(" age=").append(s.age(now)).append(" flags=").append(s.flags).append('\n');
        Files.write(path("datamonitor-status.txt"),out.toString().getBytes("UTF-8"));
    }
}
