package moi3.performance;

import moi3.i18n.HmiLanguage;

import de.vw.mib.app.framework.assembly.*;
import de.vw.mib.configuration.internal.CioIntentDataImpl;
import java.lang.reflect.*;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import de.vw.mib.cio.*;
import de.vw.mib.cio.framework.CioIdService;
import com.lge.mib3oi.dsi.base.ServiceManager;

/** Opt-in hosted app assembly. No existing tile identity or saved record is changed. */
public final class NativePerformance {
    public static final String APP="SEAT-FactoryPerformanceTile";
    static final Map<String,NativePerformanceAdapter> adapters=new HashMap<String,NativePerformanceAdapter>();
    static final Map<String,NativePerformanceGate> gates=new HashMap<String,NativePerformanceGate>();
    static CioIdService cioIds;
    private static final Set<Object> expanded=Collections.newSetFromMap(new IdentityHashMap<Object,Boolean>());
    private static final Map<CioIntent,Long> visualized=new IdentityHashMap<>();
    private NativePerformance(){}
    static Field field(Class<?> c,String name)throws Exception {
        for(;c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f;}catch(NoSuchFieldException absent){}
        throw new NoSuchFieldException(name);
    }
    /** Runs before Assembly consumes metadata, after any desktop slot expansion. */
    public static synchronized void expand(Object provider) {
        if(expanded.contains(provider))return;
        try {
            Map<?,?> apps=(Map<?,?>)field(provider.getClass(),"appIdentifier2AppDefinitionDataImpl").get(provider);
            AppDefinitionData host=null;Set<Integer> used=new HashSet<Integer>();
            for(Object value:apps.values()){AppDefinitionData a=(AppDefinitionData)value;used.add(a.getUniqueId());if("SEAT-HomeScreen".equals(a.getAppName()))host=a;}
            if(host==null)throw new IllegalStateException("SEAT home-screen host missing");
            List<AppDefinitionData> next=new ArrayList<AppDefinitionData>(Arrays.asList(host.getManagedHostedApps()));
            List<AppDefinitionData> added=new ArrayList<AppDefinitionData>();
            int slots=0;
            for(final AppDefinitionData donor:host.getManagedHostedApps())if("SEAT-CarTile".equals(donor.getAppName())) {
              slots++;
              for(final NativeTileSpec spec:NativeTileSpec.ALL){
                if(!PerformanceExtension.enabled(spec.label))continue;
                final int slot=donor.getAppInstanceId();final String instance=spec.key(slot);
                final String[] condition={donor.getStartCondition()};
                final int uid=("Performance".equals(spec.label)?"moi3:factory-performance:"+slot:"moi3:factory-"+spec.label+":"+slot).hashCode();
                if(!used.add(uid))throw new IllegalStateException("Native Performance identity collision");
                AppDefinitionData app=(AppDefinitionData)Proxy.newProxyInstance(AppDefinitionData.class.getClassLoader(),new Class<?>[]{AppDefinitionData.class},(self,m,args)->{
                    String name=m.getName();
                    if(name.equals("hashCode"))return System.identityHashCode(self);
                    if(name.equals("equals"))return self==args[0];
                    if(name.equals("getAppName"))return spec.app;
                    if(name.equals("getAppInstanceName"))return instance;
                    if(name.equals("getUniqueId"))return uid;
                    if(name.equals("getStartCondition"))return condition[0];
                    if(name.equals("setStartCondition")){condition[0]=(String)args[0];return null;}
                    if(name.equals("getAppAdapterClassName"))return "moi3.performance.NativePerformanceAdapter";
                    if(name.equals("getCioIntents")) {
                        List<CioIntentData> cios=new ArrayList<CioIntentData>();
                        for(CioIntentData c:donor.getCioIntents()) {
                            String intent=c.getActionId()==0?instance:c.getActionId()==1?"Factory"+spec.label+"Entry_"+slot:"BindFactory"+spec.label+"_"+slot;
                            cios.add(new CioIntentDataImpl((AppDefinitionData)self,c.getActionId(),c.getCioName(),c.getCioIntentClass(),c.getCioVisualizations(),intent,-1,c.getRank(),c.getUsage(),c.getForwardedCioIntentClassName(),c.getForwardedUsageName()));
                        }
                        return cios.toArray(new CioIntentData[cios.size()]);
                    }
                    try{return m.invoke(donor,args);}catch(InvocationTargetException failure){throw failure.getCause();}
                });
                added.add(app);
              }
            }
            if(slots!=6&&slots!=9)throw new IllegalStateException("Unexpected factory tile slot count: "+slots);
            next.addAll(added);
            field(host.getClass(),"managedHostedApps").set(host,next.toArray(new AppDefinitionData[next.size()]));
            expanded.add(provider);
            System.err.println("[NATIVE PERFORMANCE] Added "+added.size()+" enabled factory tiles; stock tiles retained");
        } catch(Exception failure){throw new IllegalStateException("Native Performance assembly failed",failure);}
    }
    static int saved(NativeTileSpec spec,int slot){NativePerformanceAdapter a=adapters.get(spec.key(slot));return a==null?0:a.page;}
    static void page(NativeTileSpec spec,int slot,int page){NativePerformanceAdapter a=adapters.get(spec.key(slot));if(a!=null)a.save(page);}
    static void restore(NativeTileSpec spec,int slot,int page){NativePerformanceGate gate=gates.get(spec.key(slot));if(gate!=null)gate.restore(page);}

    public static boolean isCustomTileName(String name,int slot){
        if(name==null||slot<0||slot>=9)return false;
        if(name.equals("SEAT-FactoryEnergyTile_"+slot)||name.equals("SEAT-EnergyTile_"+slot))return true;
        for(NativeTileSpec spec:NativeTileSpec.ALL){
            if(name.equals(spec.key(slot))||name.equals("SEAT-"+spec.label+"Tile_"+slot))return true;
        }
        return false;
    }

    /** A saved identity can predate registration or refer to a retired tile. */
    public static boolean isCustomTile(CioIntent intent,int slot,long identity){
        if(slot<0||slot>=9||identity==0)return false;
        if(intent!=null)return isCustomTileName(intent.getCioIntentName(),slot);
        CioIdService ids=cioIds!=null?cioIds:service(CioIdService.class);
        return ids!=null&&NativeTileMigration.isCustomIdentity(ids,slot,identity);
    }

    static void refreshAvailability(CioIntent[] intents){
        if(intents==null)return;
        boolean supported=HostedTileSkin.supportsTiles(HostedTileSkin.active());
        for(CioIntent intent:intents)if(intent instanceof ContentInformationObject){
          if(intent.getCioIntentName().startsWith("SEAT-FactoryEnergyTile_")){if(intent.isAvailable())((ContentInformationObject)intent).setAvailable(false);continue;}
          for(NativeTileSpec spec:NativeTileSpec.ALL)for(int slot=0;slot<9;slot++)if(spec.key(slot).equals(intent.getCioIntentName())){
            PerformanceExtension.applyAvailability((ContentInformationObject)intent,spec,supported);
            // Picker entries exist before their hosted adapter is started. Bind artwork here too.
            Long revision=visualized.get(intent);
            ContentInformationObject mutable=(ContentInformationObject)intent;
            if(revision==null&&de.vw.mib.graphics.image.internal.ServiceManager.imageSPI!=null){
                String icon=TileIcons.uri(spec.label);
                if(icon!=null){mutable.setCustomDynamicImage(icon);revision=-1L;}
            }
            if(revision!=null&&revision!=HmiLanguage.revision()){
                mutable.setCustomTextOfVisualization(spec.displayTitle());
                visualized.put(intent,HmiLanguage.revision());
            }
          }
        }
    }
    private static String requestRevision="",creating="";
    static void tick(){
        CioDictionary dictionary=service(CioDictionary.class);if(dictionary!=null)refreshAvailability(dictionary.getCioIntents("CreateHostedApp","SEATTile"));
        NativeTileMigration.tick();
        for(NativePerformanceGate gate:new ArrayList<NativePerformanceGate>(gates.values()))gate.refresh();
        if(!Boolean.getBoolean("moi3.oncar")&&!expanded.isEmpty())diagnostics();
    }
    /** Simulator-only exercise of the actual creation/entry CIO protocol, never data injection. */
    private static void diagnostics(){
        Properties status=new Properties();
        try {
            Path folder=Paths.get(System.getProperty("moi3.local.root","")+"/tmp");
            Properties request=new Properties();Path file=folder.resolve("native-performance-request.properties");
            if(Files.isRegularFile(file))try(InputStream in=Files.newInputStream(file)){request.load(in);}
            String revision=request.getProperty("revision","");
            if(!revision.isEmpty()&&!revision.equals(requestRevision)) {
                int slot=Integer.parseInt(request.getProperty("slot"));
                NativeTileSpec spec=NativeTileSpec.forLabel(request.getProperty("tile","Performance"));
                String action=request.getProperty("action");
                if("seedLegacy".equals(action)){NativeTileMigration.seedLegacy();requestRevision=revision;}
                else if("setting".equals(action)){
                    String setting=request.getProperty("setting");int value=Integer.parseInt(request.getProperty("value"));
                    if("background".equals(setting))TileSettingsPanel.select(2,TileBackgrounds.indexOf(value));
                    else if("values".equals(setting))TileThemeSettings.setShowValues(value!=0);
                    else if("needle".equals(setting))TileSettingsPanel.select(4,value-1);
                    else if("ticks".equals(setting))TileSettingsPanel.select(5,value);
                    else if("theme".equals(setting))TileSettingsPanel.select(1,value);
                    else if("tileTheme".equals(setting))TileThemeSettings.setTileTheme(value);
                    else if("stateColours".equals(setting))TileThemeSettings.setStateColors(value);
                    else throw new IllegalArgumentException("Unknown presentation setting: "+setting);
                    requestRevision=revision;
                }
                else if("page".equals(action)){NativePerformanceGate gate=gates.get(spec.key(slot));if(gate!=null){int page=Integer.parseInt(request.getProperty("page"));gate.choose(page);requestRevision=revision;}}
                else if("select".equals(action)) {
                    CioDictionary dictionary=service(CioDictionary.class);CioFactory factory=service(CioFactory.class);CioDispatcher dispatcher=service(CioDispatcher.class);
                    String wanted=request.getProperty("intent",spec.key(slot));
                    for(CioIntent intent:dictionary.getCioIntents("CreateHostedApp","SEATTile"))if(wanted.equals(intent.getCioIntentName())) {
                        CioIntent entry=dictionary.getCioIntent("TileEntryPoint",intent);
                        if(entry==null){if(!creating.equals(revision)){dispatcher.dispatch(intent,factory.createActionParameters(intent).setString("hostAppName","SEAT-HomeScreen").setString("hostAppInstanceName","SEAT-HomeScreen").setString("hostAppScreenArea","ScreenAreaTile"+slot).setString("hostedAppLayerLabel","Main").finishActionParams());creating=revision;}}
                        else {dispatcher.dispatch(entry,factory.createActionParameters(entry).setObject("pages",new ArrayList<Integer>()).setLong("intentId",intent.getCioIntentId()).finishActionParams());requestRevision=revision;creating="";}
                    }
                }else throw new IllegalArgumentException("Unknown native test action");
            }
            de.vw.mib.asl.clientapi.ASLClientAPIRegistry registry=service(de.vw.mib.asl.clientapi.ASLClientAPIRegistry.class);
            de.vw.mib.asl.clientapi.homescreen2.seat.HomescreenSeatApi api=registry.getAPI(de.vw.mib.asl.clientapi.homescreen2.seat.HomescreenSeatApi.class,0);
            if(api!=null&&api.attributes().isHomescreenSeatValid()&&api.attributes().getHomescreenSeat()!=null){
                Map<Long,String> names=new HashMap<Long,String>();
                for(CioIntent intent:service(CioDictionary.class).getCioIntents("CreateHostedApp","SEATTile"))names.put(intent.getCioIntentId(),intent.getCioIntentName());
                for(de.vw.mib.asl.clientapi.homescreen2.seat.TileContainerSeat tile:api.attributes().getHomescreenSeat().toArray()){
                    String prefix="desktop.slot."+tile.getPosition()+".";
                    status.setProperty(prefix+"intent",String.valueOf(names.get(tile.getCioIntentId())));
                    status.setProperty(prefix+"identity",Long.toString(tile.getCioIntentId()));
                    status.setProperty(prefix+"page",Integer.toString(tile.getPage()));
                }
            }
            if(cioIds!=null)for(NativeTileSpec spec:NativeTileSpec.ALL)status.setProperty("migration.legacy."+spec.label+".1",Long.toString(NativeTileMigration.legacyId(cioIds,spec,1)));
            status.setProperty("migration.converted",Integer.toString(NativeTileMigration.converted));
            status.setProperty("migration.paused",Boolean.toString(NativeTileMigration.paused));
            int skin=HostedTileSkin.active();
            status.setProperty("desktop.skin",Integer.toString(skin));
            status.setProperty("desktop.customTilesSupported",Boolean.toString(HostedTileSkin.supportsTiles(skin)));
            status.setProperty("settings.theme",TileThemeSettings.theme());
            status.setProperty("settings.background",Integer.toString(TileThemeSettings.background()));
            status.setProperty("settings.values",Boolean.toString(TileThemeSettings.showValues()));
            status.setProperty("settings.needle",Integer.toString(TileThemeSettings.needle()));
            status.setProperty("settings.ticks",Integer.toString(TileThemeSettings.ticks()));
            status.setProperty("settings.tileTheme",Integer.toString(TileThemeSettings.tileTheme()));
            status.setProperty("settings.stateColours",Integer.toString(TileThemeSettings.stateColors()));
            status.setProperty("settings.revision",Long.toString(TileThemeSettings.revision()));
            status.setProperty("request",requestRevision);
            for(NativeTileSpec spec:NativeTileSpec.ALL)for(int slot=0;slot<9;slot++){
                NativePerformanceGate gate=gates.get(spec.key(slot));NativePerformanceAdapter adapter=adapters.get(spec.key(slot));
                String prefix=spec.prefix(slot);
                if(gate!=null)gate.snapshot(status,prefix);
                if(adapter!=null){status.setProperty(prefix+"saved",Integer.toString(adapter.page));status.setProperty(prefix+"identity",Long.toString(adapter.identity()));}
                // Preserve the existing Performance acceptance interface.
                if("Performance".equals(spec.label)){
                    if(gate!=null)gate.snapshot(status,"slot."+slot+".");
                    if(adapter!=null){status.setProperty("slot."+slot+".saved",Integer.toString(adapter.page));status.setProperty("slot."+slot+".identity",Long.toString(adapter.identity()));}
                }
            }
            Path next=folder.resolve("native-performance-status.next");try(OutputStream out=Files.newOutputStream(next)){status.store(out,"Native Performance simulator lifecycle evidence");}Files.move(next,folder.resolve("native-performance-status.properties"),StandardCopyOption.REPLACE_EXISTING);
        }catch(Exception error){System.err.println("[NATIVE PERFORMANCE] Simulator request failed: "+error);}
    }
    private static <T> T service(Class<T> type){if(ServiceManager.bundleContext==null)return null;org.osgi.framework.ServiceReference ref=ServiceManager.bundleContext.getServiceReference(type.getName());return ref==null?null:type.cast(ServiceManager.bundleContext.getService(ref));}
}
