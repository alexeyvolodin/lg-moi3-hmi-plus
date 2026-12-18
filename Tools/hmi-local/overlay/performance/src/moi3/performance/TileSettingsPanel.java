package moi3.performance;

import moi3.i18n.HmiLanguage;

import de.vw.mib.datapool.LocalListItemControl;
import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.Rectangle;
import de.vw.mib.widgets.AbstractTemplateList;
import de.vw.mib.widgets.Button;
import de.vw.mib.widgets.ListItem;
import de.vw.mib.widgets.StaticImage;
import de.vw.mib.widgets.event.OutEventAdapter;
import de.vw.mib.widgets.interfaces.WidgetCloneFactory;
import de.vw.mib.widgets.interfaces.WidgetCloneable;
import de.vw.mib.widgets.list.ListItemTransfer;
import de.vw.mib.widgets.models.*;
import de.vw.mib.widgets.params.StaticImageParams;
import de.vw.mib.widgets.ui.ButtonUI;
import java.util.*;

/** Native dropdown and checkbox rows, constructed during setup and owned by the view/list lifecycle. */
final class TileSettingsPanel {
    private static final String PACKAGE="generated.de.vw.mib.appui.systemsettings.internal.view";
    private static final int DIAL=1,BACKGROUND=2,VALUES=3,NEEDLE=4,TICKS=5,MINMAX=6,APPEARANCE=7,DIAL_FACE=9,HIDE_TITLES=10;
    private static final int PICTURE=14,PHOTO_TIMER=15,SCOPE=17,SCOPE_FIRST=18,SCOPE_SECOND=19,SCOPE_WINDOW=20;
    private static final int RESET_TILES=21,SHIFT_SPEED=22,LAUNCH=23,LAUNCH_SPEED=24,POWER_UNIT=25,TILE_THEME=26,STATE_COLOURS=27;
    private static final int[] TILE_SUBJECTS={APPEARANCE,ShiftRpmSettings.HEADING,PICTURE,SCOPE,LAUNCH,TilePageVisibility.HEADING};
    private static final int FIRST_TILE_SUBPAGE=10;
    private static final int INFO_PADDING=16,INFO_MIN_HEIGHT=72;
    private static final Map<WidgetModel,State> STATES=new WeakHashMap<WidgetModel,State>();
    private static final Map<WidgetCloneFactory,Boolean> FACTORIES=new WeakHashMap<WidgetCloneFactory,Boolean>();
    private TileSettingsPanel() {}
    static boolean isNavigationSource(String pkg,String name){return PACKAGE.equals(pkg)&&name!=null&&(name.split("@",2)[0].equals("Ssm")||name.split("@",2)[0].equals("SYSTEM_SETUP_MAIN"));}

    static int[] activeKinds(){
        int[] themes={APPEARANCE,TILE_THEME,STATE_COLOURS,BACKGROUND,DIAL_FACE,VALUES,NEEDLE,TICKS,MINMAX,HIDE_TITLES};
        int[] controls=ShiftRpmSettings.appendRows(themes), instruments={POWER_UNIT,SHIFT_SPEED,PICTURE,PHOTO_TIMER,SCOPE,SCOPE_FIRST,SCOPE_SECOND,SCOPE_WINDOW,LAUNCH,LAUNCH_SPEED};
        int[] all=Arrays.copyOf(controls,controls.length+instruments.length);
        System.arraycopy(instruments,0,all,controls.length,instruments.length);
        int[] pages=TilePageVisibility.appendRows(all);
        int[] rows=Arrays.copyOf(pages,pages.length+1);
        rows[pages.length]=RESET_TILES;
        return rows;
    }
    private static boolean toggle(int kind){return kind==VALUES||kind==MINMAX||kind==HIDE_TITLES||ClusterMapSettings.isBoolean(kind)||TilePageVisibility.owns(kind)||VehicleSettings.owns(kind)&&!VehicleSettings.information(kind);}
    private static int subjectPage(int kind) {
        for(int i=0;i<TILE_SUBJECTS.length;i++)if(TILE_SUBJECTS[i]==kind)return FIRST_TILE_SUBPAGE+i;
        return -1;
    }
    private static boolean tileSubpage(int page){return page>=FIRST_TILE_SUBPAGE&&page<FIRST_TILE_SUBPAGE+TILE_SUBJECTS.length;}
    private static String pageTitle(int page){return tileSubpage(page)?label(TILE_SUBJECTS[page-FIRST_TILE_SUBPAGE]):HmiPlusSettings.title(page);}
    private static boolean readOnly(int kind){return VehicleSettings.information(kind)||HmiPlusSettings.creditInformation(kind)||ToolboxSettings.information(kind);}
    private static int choiceCount(int kind){
        if(kind==SCOPE_FIRST||kind==SCOPE_SECOND)return SignalScopePage.signalCount();
        if(kind==SCOPE_WINDOW)return TileThemeSettings.SCOPE_WINDOWS.length;
        if(kind==PHOTO_TIMER)return TileThemeSettings.PICTURE_SECONDS.length;
        if(kind==RESET_TILES||kind==SHIFT_SPEED||kind==LAUNCH_SPEED||kind==POWER_UNIT)return 2;
        return ToolboxSettings.owns(kind)?1:ClusterMapSettings.owns(kind)?ClusterMapSettings.count(kind):choices(kind).length;
    }
    private static String choiceLabel(int kind,int index){
        if(ToolboxSettings.owns(kind))return ToolboxSettings.value(kind);
        if(ClusterMapSettings.owns(kind))return ClusterMapSettings.option(kind,index);
        if(kind==SCOPE_FIRST||kind==SCOPE_SECOND)return SignalScopePage.signalLabel(index);
        if(kind==SCOPE_WINDOW)return TileText.format("scope.duration",TileThemeSettings.SCOPE_WINDOWS[index]);
        if(kind==PHOTO_TIMER)return TileText.format("scope.duration",TileThemeSettings.PICTURE_SECONDS[index]);
        if(kind==RESET_TILES)return TileText.text(index==0?"tiles.reset.cancel":"tiles.reset.confirm");
        if(kind==SHIFT_SPEED)return TileText.text(index==0?"tile.page.realSpeed":"tile.page.clusterSpeed");
        if(kind==LAUNCH_SPEED)return TileText.text(index==0?"tile.page.realSpeed":"tiles.clusterSpeed");
        if(kind==POWER_UNIT)return index==0?"kW":TileText.text("tiles.powerUnit.horsepower");
        if(kind==DIAL)return choices(kind)[index];
        if(kind==TILE_THEME)return TileText.text("tiles.theme."+index);
        if(kind==STATE_COLOURS)return TileText.text("tiles.stateColours."+index);
        if(kind==DIAL_FACE)return TileText.text("tiles.face."+DialFace.values()[index].id);
        if(kind==BACKGROUND)return TileText.text("tiles.background."+TileBackgrounds.idAt(index));
        return TileText.text((kind==NEEDLE?"tiles.colour.":"tiles.ticks.")+index);
    }
    static boolean isTarget(String viewPackage,String name) {
        if(!PACKAGE.equals(viewPackage)||name==null)return false;
        int at=name.indexOf('@');if(at>=0)name=name.substring(0,at);
        return "Ssd".equals(name)||"SYSTEM_SETUP_DISPLAY".equals(name);
    }
    static void registerFactory(WidgetCloneFactory factory){FACTORIES.put(factory,Boolean.TRUE);}

    /** Intercepts the ORIGINAL factory attachment, before list initialization. */
    static WidgetCloneFactory cloneFactory(final WidgetCloneFactory factory) {
        WidgetCloneFactory navigation=NavTileMapBinding.wrap(factory);if(navigation!=factory)return navigation;
        if(!FACTORIES.containsKey(factory))return factory;
        return new AuthoredFactory(factory);
    }
    private static final class AuthoredFactory implements WidgetCloneFactory {
        final WidgetCloneFactory nativeFactory;
        AuthoredFactory(WidgetCloneFactory nativeFactory){this.nativeFactory=nativeFactory;}
        public WidgetCloneable createWidgetCloneable(WidgetCloneable source) {
            if(source instanceof Row)return ((Row)source).copy();
            if(source instanceof NativeExpertMenu.Row)return ((NativeExpertMenu.Row)source).copy();
            if(source instanceof ClusterSettingsNavigation.Entry)return ((ClusterSettingsNavigation.Entry)source).copy();
            if(nativeFactory==null)throw new IllegalArgumentException("Non-authored dropdown row");
            return nativeFactory.createWidgetCloneable(source);
        }
        public void destroyWidgetCloneable(WidgetCloneable item) {
            if(item instanceof Row)((Row)item).dispose();
            else if(item instanceof NativeExpertMenu.Row)((NativeExpertMenu.Row)item).dispose();
            else if(item instanceof ClusterSettingsNavigation.Entry)((ClusterSettingsNavigation.Entry)item).dispose();
            else nativeFactory.destroyWidgetCloneable(item);
        }
    }
    static void install(ViewModel view) {
        if(stateOf(view)!=null)throw new IllegalStateException("Settings tree already installed");
        WidgetModel toggle=NativeSettingsWidgets.find(view,"ProximityOnOff"),choice=NativeSettingsWidgets.find(view,"BrightnessDD"),popup=NativeSettingsWidgets.find(view,"DropDownBrightness");
        if(!(toggle instanceof ListItemModel)||!(choice instanceof ListItemModel)||!(popup instanceof DropDownModel)
                ||!(toggle.getParent() instanceof AbstractTemplateList)||toggle.getParent()!=choice.getParent())
            throw new IllegalStateException("Unsupported Screen settings structure; native screen kept");
        AbstractTemplateList list=(AbstractTemplateList)toggle.getParent();
        if(!(list.getWidgetCloneFactory() instanceof AuthoredFactory))throw new IllegalStateException("Initial clone-factory hook missing; native screen kept");
        ClusterMapSettings.reload();
        State state=new State(view,list,(ContainerModel)popup.getParent(),toggle,choice,(DropDownModel)popup);
        // Construct off-tree. A missing template/property never leaves a partially installed screen.
        for(int kind:activeKinds()){Row row=state.make(kind,false);row.set_availableInVariant(false);state.masters.add(row);}
        for(int kind:ClusterMapSettings.kinds()){
            Row row=state.make(kind,false);row.set_availableInVariant(false);state.masters.add(row);
            if(kind==MapSourceSettings.CLUSTER){Row source=state.make(MapSourceSettings.TILE,false);source.set_availableInVariant(false);state.masters.add(source);}
        }
        for(int kind:ToolboxSettings.kinds()){Row row=state.make(kind,false);row.set_availableInVariant(false);state.masters.add(row);}
        for(int kind:HmiPlusSettings.kinds()){Row row=state.make(kind,false);row.set_availableInVariant(false);state.masters.add(row);}
        for(int kind:HmiPlusSettings.creditRows()){Row row=state.make(kind,false);row.set_availableInVariant(false);state.masters.add(row);}
        for(int kind:VehicleSettings.kinds()){Row row=state.make(kind,false);row.set_availableInVariant(false);state.masters.add(row);}
        state.original=list.getChildren();
        state.originalOverlays=state.overlays.getChildren();state.originalTransfer=list.getListItemTransfer();
        STATES.put(list,state);
        try {
            state.prepareHeading();
            state.prepareBack();
            state.prepareUpdateOverlay();
            state.overlays.setChildren(append(state.originalOverlays,state.popups));
            list.setListItemTransfer(authoredTransfer(state.originalTransfer));
            List<WidgetModel> children=new ArrayList<>(Arrays.asList(append(state.original,state.masters)));
            if(state.expertMenu!=null)state.expertMenu.addTo(children);
            list.setChildren(children.toArray(new WidgetModel[0]));
        } catch(RuntimeException failure){rollback(view);throw failure;}
        catch(Error failure){rollback(view);throw failure;}
    }
    private static WidgetModel[] append(WidgetModel[] original,List<? extends WidgetModel> extra) {
        WidgetModel[] result=Arrays.copyOf(original,original.length+extra.size());
        for(int i=0;i<extra.size();i++)result[original.length+i]=extra.get(i);return result;
    }
    static void initialized(ViewModel view){
        State state=stateOf(view);
        if(state==null)return;
        state.live=true;
        if(state.categoryBack!=null)state.categoryBack.getController().addOutEventListener(state.backListener);
        // The factory transition can paint this view before activation.
        int page=ClusterSettingsNavigation.peekRequest();
        if(state.page!=page)state.showPage(page);
        state.refresh();
        state.syncUpdateOverlay();
    }
    static void activated(ViewModel view){
        // The shared Screen view can activate again without another init.
        State state=stateOf(view);
        if(state==null)return;
        int page=ClusterSettingsNavigation.takeRequest();
        // A repeated activation without a departure belongs to the same entry.
        // A new activation after deactivation is a fresh factory Display visit.
        if(page==ClusterSettingsNavigation.SCREEN&&state.active&&state.page!=ClusterSettingsNavigation.SCREEN)page=state.page;
        if(state.page!=page)state.showPage(page);
        state.active=true;
        if(state.languageRevision!=HmiLanguage.revision())state.refresh();
        state.syncUpdateOverlay();
    }
    static void deactivated(ViewModel view){State state=stateOf(view);if(state!=null){state.active=false;if(state.expertMenu!=null)state.expertMenu.close();}}
    static void deinitialized(ViewModel view){State state=stateOf(view);if(state!=null){state.live=false;state.showPage(ClusterSettingsNavigation.SCREEN);}}
    static void rollback(ViewModel view) {
        State state=stateOf(view);if(state==null)return;
        if(state.live)throw new IllegalStateException("Cannot remove settings from an initialized view");
        state.showPage(ClusterSettingsNavigation.SCREEN);
        state.restoreBack();
        state.list.setChildren(state.original);state.list.setListItemTransfer(state.originalTransfer);state.overlays.setChildren(state.originalOverlays);
        if(state.expertMenu!=null)state.expertMenu.dispose();
        for(Row row:new ArrayList<Row>(state.rows))row.dispose();STATES.remove(state.list);
        // Generated teardown detaches the factory. Replacing it here would create/validate a LUT outside init.
    }
    static void tick(){NavTileMapBinding.tick();StartStopSettings.tick();for(State state:new ArrayList<State>(STATES.values()))if(state.live){
        if(state.active&&state.page==ClusterSettingsNavigation.EXPERT)state.syncExpert();
        // Keep the native list in place while polling values. Its row-height notifications handle reflow.
        if(state.page==ClusterSettingsNavigation.TOOLBOX||state.page==ClusterSettingsNavigation.VEHICLE)state.syncValues();
        state.syncUpdateOverlay();
        if(state.revision!=TileThemeSettings.revision()||state.clusterRevision!=ClusterMapSettings.revision()||state.languageRevision!=HmiLanguage.revision()
            ||!state.resetStatus.equals(NativeTileMigration.resetStatus()))state.refresh();
    }}
    private static State stateOf(ViewModel view){if(view==null)return null;WidgetModel donor=NativeSettingsWidgets.find(view,"ProximityOnOff");return donor==null?null:STATES.get(donor.getParent());}
    private static State activeState(){for(State state:STATES.values())if(state.live&&state.active)return state;return null;}
    static boolean active(){return activeState()!=null;}
    static boolean openExpert(String group){State state=activeState();return state!=null&&state.openExpert(group);}
    static void closeExpert(){State state=activeState();if(state!=null)state.closeExpert();}
    static ListItemTransfer authoredTransfer(final ListItemTransfer nativeTransfer) {
        return new ListItemTransfer(){public boolean transferData(ListItemModel item,int id,int index) {
            if(item instanceof ClusterSettingsNavigation.Entry)return index==0;
            if(item instanceof NativeExpertMenu.Row)return ((NativeExpertMenu.Row)item).sync(index);
            if(item instanceof Row){Row row=(Row)item;if(row.state!=null&&row.option&&(index<0||index>=row.optionCount()))return false;row.sync(index);return true;}
            return nativeTransfer==null||nativeTransfer.transferData(item,id,index);
        }};
    }
    static String[] choices(int kind) {
        if(kind==DIAL_FACE)return TileThemeSettings.DIAL_FACE_LABELS;
        if(kind==TILE_THEME)return TileThemeSettings.THEME_LABELS;
        if(kind==STATE_COLOURS)return TileThemeSettings.STATES_LABELS;
        return kind==DIAL?TileThemeSettings.DIAL_LABELS:kind==BACKGROUND?TileThemeSettings.BACKGROUND_LABELS:kind==NEEDLE?TileThemeSettings.NEEDLE_LABELS:TileThemeSettings.TICK_LABELS;
    }
    /** A solid surface keeps progress readable over the scrolling native rows. */
    public static final class UpdateBackdropUI extends de.vw.mib.widgets.ui.AbstractWidgetUI {
        private de.vw.mib.graphics.drawable.shape.RectangleDrawable rectangle;
        @Override public void paint(Graphics3D graphics,ViewModel view,WidgetModel widget,Rectangle clip,Rectangle bounds,
                                    boolean debug,float alpha,int effect){
            try{
                if(rectangle==null){rectangle=graphics.getDrawableManager().createRectangleDrawable();rectangle.setName("HMI+ update progress");}
                rectangle.set(0,0,widget.get_width(),widget.get_height());
                rectangle.setColor(new de.vw.mib.graphics.Color4f(.08f,.08f,.08f));
                rectangle.setAlpha(alpha);rectangle.draw();
            }catch(de.vw.mib.graphics.drawable.DrawableException failure){logDrawableError(failure);}
        }
        @Override public void deInit(){disposeDrawable(rectangle);rectangle=null;super.deInit();}
    }
    static int selected(int kind){
        if(ToolboxSettings.owns(kind))return 0;
        if(ClusterMapSettings.owns(kind))return ClusterMapSettings.selected(kind);
        if(kind==SCOPE_FIRST||kind==SCOPE_SECOND)return SignalScopePage.signalIndex(TileThemeSettings.scopeSignal(kind==SCOPE_FIRST));
        if(kind==SCOPE_WINDOW)return TileThemeSettings.scopeWindow();
        if(kind==PHOTO_TIMER)return TileThemeSettings.pictureDuration();
        if(kind==SHIFT_SPEED)return TileThemeSettings.shiftSpeedKind()==VehicleReadings.CLUSTER_SPEED?1:0;
        if(kind==LAUNCH_SPEED)return TileThemeSettings.launchSpeedKind()==VehicleReadings.CLUSTER_SPEED?1:0;
        if(kind==POWER_UNIT)return TileThemeSettings.powerInHorsepower()?1:0;
        if(kind==TILE_THEME)return TileThemeSettings.tileTheme();
        if(kind==STATE_COLOURS)return TileThemeSettings.stateColors();
        if(kind==DIAL_FACE)return TileThemeSettings.dialFace().ordinal();
        return kind==DIAL?TileThemeSettings.dial():kind==BACKGROUND?TileBackgrounds.indexOf(TileThemeSettings.background()):kind==NEEDLE?TileThemeSettings.needle()-1:TileThemeSettings.ticks();
    }
    static void select(int kind,int index) {
        if(ClusterMapSettings.owns(kind)){ClusterMapSettings.select(kind,index);return;}
        if(kind==SCOPE_FIRST||kind==SCOPE_SECOND){
            if(index>=0&&index<SignalScopePage.signalCount())TileThemeSettings.setScopeSignal(kind==SCOPE_FIRST,SignalScopePage.signalId(index));
        }else if(kind==SCOPE_WINDOW)TileThemeSettings.setScopeWindow(index);
        else if(kind==PHOTO_TIMER)TileThemeSettings.setPictureDuration(index);
        else if(kind==SHIFT_SPEED)TileThemeSettings.setShiftSpeedSource(index);
        else if(kind==LAUNCH_SPEED)TileThemeSettings.setLaunchSpeedSource(index);
        else if(kind==POWER_UNIT)TileThemeSettings.setPowerUnit(index);
        else if(kind==TILE_THEME)TileThemeSettings.setTileTheme(index);
        else if(kind==STATE_COLOURS)TileThemeSettings.setStateColors(index);
        else if(kind==DIAL_FACE)TileThemeSettings.setDialFace(index);
        else if(kind==DIAL)TileThemeSettings.setDial(index);else if(kind==BACKGROUND)TileThemeSettings.setBackground(TileBackgrounds.idAt(index));
        else if(kind==NEEDLE){if(index>=0&&index<TileThemeSettings.NEEDLE_LABELS.length)TileThemeSettings.setNeedle(index+1);}else if(kind==TICKS)TileThemeSettings.setTicks(index);
    }
    private static String label(int kind){
        if(HmiPlusSettings.owns(kind)||HmiPlusSettings.creditInformation(kind))return HmiPlusSettings.label(kind);
        if(VehicleSettings.owns(kind))return VehicleSettings.label(kind);
        if(ToolboxSettings.owns(kind))return ToolboxSettings.label(kind);
        if(kind==ShiftRpmSettings.HEADING||ShiftRpmSettings.owns(kind))return ShiftRpmSettings.label(kind);
        if(ClusterMapSettings.owns(kind))return ClusterMapSettings.shortLabel(kind);
        if(TilePageVisibility.owns(kind))return TilePageVisibility.label(kind);
        switch(kind){
            case PICTURE:return TileText.text("tile.group.PictureFrame");
            case PHOTO_TIMER:return TileText.text("tiles.picture.duration");
            case SHIFT_SPEED:case LAUNCH_SPEED:return TileText.text("tiles.shiftSpeedSource");
            case POWER_UNIT:return TileText.text("tiles.powerUnit");
            case LAUNCH:return TileText.text("tile.group.LaunchTimer");
            case SCOPE:return TileText.text("tile.group.SignalScope");
            case SCOPE_FIRST:return TileText.text("scope.first");
            case SCOPE_SECOND:return TileText.text("scope.second");
            case SCOPE_WINDOW:return TileText.text("scope.timeWindow");
            case RESET_TILES:return TileText.text("tiles.reset.title");
            case TilePageVisibility.HEADING:return TileText.text("tiles.pages");
            case APPEARANCE:return TileText.text("tiles.appearance");
            case TILE_THEME:return TileText.text("tiles.theme");
            case STATE_COLOURS:return TileText.text("tiles.stateColours");
            case DIAL:return TileText.text("tiles.gaugeStyle");
            case BACKGROUND:return TileText.text("tiles.background");
            case DIAL_FACE:return TileText.text("tiles.dialFace");
            case VALUES:return TileText.text("tiles.showGaugeValues");
            case NEEDLE:return TileText.text("tiles.pointerColour");
            case TICKS:return TileText.text("tiles.tickDensity");
            case MINMAX:return TileText.text("tiles.showMinMax");
            case HIDE_TITLES:return TileText.text("tiles.hideTitles");
            default:throw new IllegalArgumentException("Unknown appearance setting: "+kind);
        }
    }
    private static WidgetModel optionDonor(DropDownModel popup) {
        for(WidgetModel child:popup.get_dropDownListRef().getChildren())if(child instanceof ListItemModel)return child;
        throw new IllegalStateException("Native dropdown has no option template");
    }
    private static final class State {
        String resetStatus="";
        final ViewModel view;
        final AbstractTemplateList list;
        final Map<WidgetModel,Boolean> availability=new IdentityHashMap<WidgetModel,Boolean>();
        final Map<ListItemModel,de.vw.mib.list.ListItemControl> nativeControls=new IdentityHashMap<ListItemModel,de.vw.mib.list.ListItemControl>();
        final LocalListItemControl hiddenControl=new LocalListItemControl(0);
        int page=ClusterSettingsNavigation.SCREEN;
        int expertBackPage;
        final NativeExpertMenu expertMenu;
        TextAreaModel heading;String headingText;
        AbstractButtonModel nativeBack,categoryBack;
        ContainerModel backParent;WidgetModel[] originalBackChildren;boolean backVisible;
        final ContainerModel overlays;
        final WidgetModel toggle,choice;
        final DropDownModel popup;
        final List<Row> masters=new ArrayList<Row>();
        final List<WidgetModel> popups=new ArrayList<WidgetModel>();
        StaticImage updateBackdrop;
        TextAreaModel updateMessage;
        final Set<Row> rows=Collections.newSetFromMap(new IdentityHashMap<Row,Boolean>());
        final Map<Integer,DropDownModel> dropdowns=new HashMap<Integer,DropDownModel>();
        WidgetModel[] original,originalOverlays;
        ListItemTransfer originalTransfer;
        boolean live,active;
        long revision=-1,clusterRevision=-1,languageRevision=-1;
        State(ViewModel view,AbstractTemplateList list,ContainerModel overlays,WidgetModel toggle,WidgetModel choice,DropDownModel popup){
            this.view=view;this.list=list;this.overlays=overlays;this.toggle=toggle;this.choice=choice;this.popup=popup;
            NativeExpertMenu model=null;
            try {
                NativeExpertMenu.Model expert=HmiPlusSettings.expertMenu();
                if(expert!=null)model=new NativeExpertMenu(expert,list,choice,popup,new AuthoredFactory(null));
            }catch(RuntimeException failure){System.err.println("[EXPERT SETTINGS] Native rows unavailable: "+failure);}
            expertMenu=model;
            if(expertMenu!=null)popups.add(expertMenu.popup);
        }
        void prepareHeading(){
            WidgetModel header=NativeSettingsWidgets.find(view,"Headline");WidgetModel text=NativeSettingsWidgets.find(header,"TextLabel");
            if(text instanceof TextAreaModel){heading=(TextAreaModel)text;headingText=heading.get_text();}
        }
        void prepareBack(){
            WidgetModel donor=NativeSettingsWidgets.find(NativeSettingsWidgets.find(view,"Headline"),"ButtonClose");
            if(!(donor instanceof AbstractButtonModel)||!(donor.getParent() instanceof ContainerModel))return;
            nativeBack=(AbstractButtonModel)donor;backVisible=nativeBack.is_visible();backParent=(ContainerModel)donor.getParent();originalBackChildren=backParent.getChildren();
            categoryBack=(AbstractButtonModel)NativeSettingsWidgets.copyAction(donor,null,"HMIPlus_Category_Back");
            categoryBack.set_visible(false);categoryBack.getController().addOutEventListener(backListener);
            backParent.setChildren(append(originalBackChildren,Collections.singletonList((WidgetModel)categoryBack)));
        }
        void prepareUpdateOverlay(){
            // This sits in the fixed overlay layer, not the scrolling settings list.
            int width=800,height=210,x=Math.max(0,(overlays.get_width()-width)/2),y=Math.max(90,(overlays.get_height()-height)/3);
            StaticImageParams panel=new StaticImageParams();panel.x=x;panel.y=y;panel.width=width;panel.height=height;
            panel.layoutable=false;panel.visible=false;
            updateBackdrop=new StaticImage();updateBackdrop.init(panel,"HMIPlus_Update_Progress_Backdrop",0);
            updateBackdrop.setUI(new UpdateBackdropUI());popups.add(updateBackdrop);
            updateMessage=(TextAreaModel)NativeSettingsWidgets.copy(NativeSettingsWidgets.find(toggle,"TextLabel"),null,
                    Collections.<WidgetModel,WidgetModel>emptyMap(),"HMIPlus_Update_Progress_Text");
            updateMessage.set_layoutable(false);updateMessage.set_x(x+32);updateMessage.set_y(y+28);
            updateMessage.set_width(width-64);updateMessage.set_height(height-56);
            updateMessage.set_alignmentHorizontal(AbstractTextModel.ALIGNMENTHORIZONTAL_CENTER);
            updateMessage.set_alignmentVertical(TextAreaModel.ALIGNMENTVERTICAL_CENTER);
            updateMessage.set_colorForeground(de.vw.mib.graphics.Color.WHITE);
            updateMessage.set_lineBreakMode(TextAreaModel.LINEBREAKMODE_CHARACTER_ON_TRUNCATION);
            updateMessage.set_shorten(false);updateMessage.set_visible(false);popups.add(updateMessage);
        }
        void syncUpdateOverlay(){
            if(updateBackdrop==null)return;
            boolean visible=live&&page==ClusterSettingsNavigation.TOOLBOX&&ToolboxSettings.progressVisible();
            if(visible)updateMessage.set_text(ToolboxSettings.progressText());
            updateBackdrop.set_visible(visible);updateMessage.set_visible(visible);
        }
        final OutEventAdapter backListener=new OutEventAdapter(){public void outHMIEventFired(String event){
            if(!live||!"released".equals(event)||!categoryBack.is_visible())return;
            if(tileSubpage(page))showPage(ClusterSettingsNavigation.TILES);
            else if(page!=ClusterSettingsNavigation.EXPERT)showPage(ClusterSettingsNavigation.HOME);
            else if(expertMenu.back())syncExpert();
            else closeExpert();
        }};
        boolean openExpert(String group) {
            if(expertMenu==null)return false;
            if(page!=ClusterSettingsNavigation.EXPERT)expertBackPage=page;
            expertMenu.open(group);
            showPage(ClusterSettingsNavigation.EXPERT);
            return true;
        }
        void closeExpert(){if(page==ClusterSettingsNavigation.EXPERT)showPage(expertBackPage);}
        void syncExpert(){
            String title=expertMenu.title();
            if(heading!=null&&!title.equals(heading.get_text()))heading.set_text(title);
            expertMenu.sync();
        }
        void restoreBack(){
            if(categoryBack==null)return;
            categoryBack.getController().removeOutEventListener(backListener);nativeBack.set_visible(backVisible);backParent.setChildren(originalBackChildren);
        }
        boolean visibleOnPage(int kind){
            if(kind==PICTURE&&!PerformanceExtension.enabled("PictureFrame")||
               kind==SCOPE&&!PerformanceExtension.enabled("SignalScope")||
               kind==LAUNCH&&!PerformanceExtension.enabled("LaunchTimer")||
               kind==POWER_UNIT&&!PerformanceExtension.enabled("Performance"))return false;
            if(subjectPage(kind)>=0||kind==RESET_TILES)return page==ClusterSettingsNavigation.TILES;
            if(kind==PHOTO_TIMER)return page==subjectPage(PICTURE);
            if(kind>=SCOPE_FIRST&&kind<=SCOPE_WINDOW)return page==subjectPage(SCOPE);
            if(kind==SHIFT_SPEED||ShiftRpmSettings.owns(kind))return page==subjectPage(ShiftRpmSettings.HEADING);
            if(kind==LAUNCH_SPEED)return page==subjectPage(LAUNCH);
            if(TilePageVisibility.owns(kind))return page==subjectPage(TilePageVisibility.HEADING);
            if(HmiPlusSettings.owns(kind)){
                return page==(kind==HmiPlusSettings.NATIVE_NAVIGATION?ClusterSettingsNavigation.CLUSTER:ClusterSettingsNavigation.HOME);
            }
            if(HmiPlusSettings.creditInformation(kind))return page==ClusterSettingsNavigation.CREDITS;
            if(VehicleSettings.owns(kind))return page==ClusterSettingsNavigation.VEHICLE&&(!VehicleSettings.information(kind)||VehicleSettings.showInformation(kind));
            if(ToolboxSettings.owns(kind))return page==ClusterSettingsNavigation.TOOLBOX;
            if(ClusterMapSettings.owns(kind))return page==ClusterSettingsNavigation.CLUSTER;
            if(page!=subjectPage(APPEARANCE))return false;
            if(kind==STATE_COLOURS)return TileThemeSettings.tileTheme()!=TileThemeSettings.THEME_STANDARD;
            return true;
        }
        void showPage(int next){
            ToolboxSettings.cancelConfirmationWhenLeaving(next);
            if(page==ClusterSettingsNavigation.EXPERT&&next!=page)expertMenu.close();
            boolean custom=next!=ClusterSettingsNavigation.SCREEN;
            if(custom&&page==ClusterSettingsNavigation.SCREEN){
                for(WidgetModel child:original){
                    availability.put(child,child.is_availableInVariant());
                    // The generated view may refresh visibility while the HMI+ page is active.
                    // Suppress its native list items for the duration of this visit.
                    if(child instanceof ListItemModel){
                        ListItemModel item=(ListItemModel)child;
                        nativeControls.put(item,item.getListItemControl());
                        item.setListItemControl(hiddenControl);
                    }
                    child.set_availableInVariant(false);
                }
            }else if(!custom&&page!=ClusterSettingsNavigation.SCREEN){
                for(Map.Entry<ListItemModel,de.vw.mib.list.ListItemControl> entry:nativeControls.entrySet()){
                    ListItemModel item=entry.getKey();
                    if(item.getListItemControl()==hiddenControl)item.setListItemControl(entry.getValue());
                }
                nativeControls.clear();
                for(Map.Entry<WidgetModel,Boolean> item:availability.entrySet())item.getKey().set_availableInVariant(item.getValue());
                availability.clear();
            }
            page=next;
            // All templates are constructed before native init. Availability changes use the native list LUT.
            {
                for(Row row:masters)row.set_availableInVariant(custom&&visibleOnPage(row.kind));
                if(next==ClusterSettingsNavigation.EXPERT)syncExpert();
                else if(heading!=null)heading.set_text(custom?pageTitle(next):headingText);
                boolean category=custom&&next!=ClusterSettingsNavigation.HOME;
                if(categoryBack!=null){nativeBack.set_visible(backVisible&&!category);categoryBack.set_visible(category);}
            }
            if(live&&next!=ClusterSettingsNavigation.EXPERT){list.invalidateList();list.setValue(0);}
            syncUpdateOverlay();
        }
        Row make(int kind,boolean option) {
            Row row=new Row(this,kind,option);
            if(readOnly(kind)){
                // Credits and information use the factory label without action-row artwork.
                NativeSettingsWidgets.copy(toggle,row,Collections.<WidgetModel,WidgetModel>emptyMap(),"HMIPlus_Settings_"+kind,true);
                row.set_targetId(-1000-kind);
                row.text=(TextAreaModel)NativeSettingsWidgets.copy(NativeSettingsWidgets.find(toggle,"TextLabel"),null,Collections.<WidgetModel,WidgetModel>emptyMap(),"TextLabel");
                if(HmiPlusSettings.creditNote(kind)){
                    de.vw.mib.graphics.font.FontAttribs donorFont=row.text.get_font();
                    de.vw.mib.graphics.font.FontAttribs font=donorFont==null
                            ?new de.vw.mib.graphics.font.FontAttribs():new de.vw.mib.graphics.font.FontAttribs(donorFont);
                    font.setSize(26);
                    row.text.set_font(font);
                }
                int height=kind==HmiPlusSettings.CREDIT_PURCHASE_WARNING?120:72;
                row.set_height(height);row.text.set_layoutable(false);row.text.set_x(18);row.text.set_y(0);
                row.text.set_width(Math.max(1,row.get_width()-36));row.text.set_height(height);
                if(kind==HmiPlusSettings.CREDIT_PURCHASE_WARNING){
                    row.text.set_lineBreakMode(TextAreaModel.LINEBREAKMODE_WORD);
                    row.text.set_shorten(false);
                    row.text.set_hideMode(TextAreaModel.HIDEMODE_NONE);
                    row.text.set_dynamicResizeDirection(TextAreaModel.DYNAMICRESIZEDIRECTION_NONE);
                }
                row.set_selectedButtonRefs(new AbstractButtonModel[0]);row.set_effectWidgetRefs(new WidgetModel[0]);
                if(kind==HmiPlusSettings.CREDIT_DEVELOPER)attachHiddenCreditAction(row,row.text.get_width());
                if(kind==HmiPlusSettings.CREDIT_COPYRIGHT&&expertMenu!=null)attachHiddenCreditAction(row,288);
                row.setChildren(row.button==null?new WidgetModel[]{row.text}:new WidgetModel[]{row.text,row.button});
                if(ToolboxSettings.information(kind))row.prepareUpdateInfo();
                row.control=new LocalListItemControl(1);row.setListItemControl(row.control);rows.add(row);row.sync(0);return row;
            }
            if((HmiPlusSettings.owns(kind)||subjectPage(kind)>=0)&&ClusterSettingsNavigation.navigationTemplate()!=null){
                NativeSettingsWidgets.copy(ClusterSettingsNavigation.navigationTemplate(),row,Collections.<WidgetModel,WidgetModel>emptyMap(),"HMIPlus_Settings_"+kind);
                row.set_targetId(-1000-kind);
                row.button=(AbstractButtonModel)NativeSettingsWidgets.find(row,"Button");row.text=(TextAreaModel)NativeSettingsWidgets.find(row,"TextLabel");
                row.control=new LocalListItemControl(1);row.setListItemControl(row.control);row.button.getController().addOutEventListener(row.listener);rows.add(row);row.sync(0);return row;
            }
            IdentityHashMap<WidgetModel,WidgetModel> external=new IdentityHashMap<WidgetModel,WidgetModel>();
            WidgetModel donor;
            if(option)donor=optionDonor(popup);
            else if(toggle(kind))donor=toggle;
            else if(kind==ClusterMapSettings.RESTART||ToolboxSettings.owns(kind)||HmiPlusSettings.owns(kind)||subjectPage(kind)>=0)donor=choice;
            else if(ClusterPixelControl.owns(kind)){external.put(popup,popup);donor=choice;}
            else {
                DropDownModel drop=dropdowns.get(kind);
                if(drop==null) {
                    drop=(DropDownModel)NativeSettingsWidgets.copy(popup,null,external,"HMIPlus_DropDown_"+kind);dropdowns.put(kind,drop);popups.add(drop);
                    AbstractTemplateList options=(AbstractTemplateList)drop.get_dropDownListRef();Row item=make(kind,true);
                    // First attachment to a NEW list: no previous factory, no premature validation.
                    options.setWidgetCloneFactory(new AuthoredFactory(null));options.setListItemTransfer(authoredTransfer(null));
                    WidgetModel[] children=options.getChildren();List<WidgetModel> next=new ArrayList<WidgetModel>();
                    for(WidgetModel child:children)next.add(child instanceof ListItemModel?item:child);
                    options.setChildren(next.toArray(new WidgetModel[next.size()]));
                }
                external.put(popup,drop);donor=choice;
            }
            if(kind==ClusterMapSettings.RESTART||ToolboxSettings.owns(kind)||HmiPlusSettings.owns(kind)||subjectPage(kind)>=0)NativeSettingsWidgets.copyAction(donor,row,"HMIPlus_Settings_"+kind);
            else NativeSettingsWidgets.copy(donor,row,external,"HMIPlus_Settings_"+kind+(option?"_Option":""),kind==ClusterMapSettings.STATUS);
            row.set_targetId(-1000-kind);
            row.control=new LocalListItemControl(option?row.optionCount():1);row.setListItemControl(row.control);
            row.button=(AbstractButtonModel)NativeSettingsWidgets.find(row,option?"Button":toggle(kind)?"Button":"DropDownButton");
            row.text=(TextAreaModel)NativeSettingsWidgets.find(row,option?"Label":"TextLabel");
            row.value=option||toggle(kind)?null:(TextAreaModel)NativeSettingsWidgets.find(row,"CurrentBrightness");
            if(row.button==null||row.text==null||(!option&&!toggle(kind)&&row.value==null))throw new IllegalStateException("Unsupported native row children");
            if(ToolboxSettings.owns(kind)){
                WidgetModel arrow=NativeSettingsWidgets.find(row,"ArrowGlowContainer");if(arrow!=null)arrow.set_visible(false);
                row.text.set_width(760);row.value.set_x(800);row.value.set_width(550);
                row.value.set_lineBreakMode(TextAreaModel.LINEBREAKMODE_CHARACTER_ON_TRUNCATION);
                row.value.set_shorten(false);
            }
            if(option&&kind==NEEDLE){
                // Fit seven colour choices in the native 495 px dropdown, including the gaps.
                int originalHeight=row.get_height(),height=68;
                row.set_height(height);
                row.button.set_height(height);
                for(WidgetModel child:((ContainerModel)row.button).getChildren())
                    if(child.get_height()==originalHeight)child.set_height(height);
            }
            if(ClusterPixelControl.owns(kind)&&!option)row.pixels=new ClusterPixelControl(row,kind,optionDonor(popup),view,new Runnable(){public void run(){syncValues();}});
            row.button.getController().addOutEventListener(row.listener);rows.add(row);row.sync(0);return row;
        }
        private void attachHiddenCreditAction(Row row,int width){
            Button hit=(Button)NativeSettingsWidgets.copyAction(NativeSettingsWidgets.find(choice,"DropDownButton"),null,"Button");
            hit.set_layoutable(false);hit.set_x(row.text.get_x());hit.set_y(row.text.get_y());
            hit.set_width(Math.min(width,row.text.get_width()));hit.set_height(row.text.get_height());
            hit.set_interactive(true);
            hit.setUI(new ButtonUI(){
                // The native hit test ignores fully transparent widgets. Keep the touch region and draw only the label.
                @Override public void paint(Graphics3D g,ViewModel view,WidgetModel widget,Rectangle clipArea,Rectangle bounds,
                                            boolean drawBoundingBox,float alpha,int widgetEffect){}
            });
            row.button=hit;
            hit.getController().addOutEventListener(row.listener);
        }
        void refresh(){
            revision=TileThemeSettings.revision();clusterRevision=ClusterMapSettings.revision();
            resetStatus=NativeTileMigration.resetStatus();
            if(languageRevision!=HmiLanguage.revision()){
                languageRevision=HmiLanguage.revision();
                if(heading!=null&&page!=ClusterSettingsNavigation.SCREEN)heading.set_text(page==ClusterSettingsNavigation.EXPERT?expertMenu.title():pageTitle(page));
            }
            // Transfer already synchronizes future clones. Requeuing list content here can resolve
            // a previously visible row while the settings list is changing pages.
            syncValues();
            if(page==subjectPage(APPEARANCE)){
                boolean changed=false;
                for(Row row:masters)if(row.kind==STATE_COLOURS){
                    boolean available=visibleOnPage(row.kind);
                    if(row.is_availableInVariant()!=available){
                        row.set_availableInVariant(available);
                        changed=true;
                    }
                }
                // Update on the settings tick, outside the dropdown's release callback.
                if(changed&&live)list.invalidateList();
            }
        }
        // Text/check state can update during release; list invalidation stays on the next tick.
        void syncValues(){for(Row row:new ArrayList<Row>(rows))row.sync(row.index);for(Row row:masters)if(VehicleSettings.information(row.kind))row.set_availableInVariant(visibleOnPage(row.kind));}
    }
    private static final class Row extends ListItem {
        final State state;
        final int kind;
        final boolean option;
        LocalListItemControl control;
        ClusterPixelControl pixels;
        AbstractButtonModel button;
        TextAreaModel text,value;
        int index;
        Row(){this(null,0,false);}
        Row(State state,int kind,boolean option){this.state=state;this.kind=kind;this.option=option;}
        Row copy(){return state.make(kind,option);}
        int optionCount(){return choiceCount(kind);}
        @Override public void init(ViewModel view){super.init(view);if(control!=null)setListItemControl(control);if(button!=null)button.getController().addOutEventListener(listener);}
        @Override public void deInit(){if(button!=null)button.getController().removeOutEventListener(listener);super.deInit();}
        void prepareUpdateInfo(){
            text.set_y(INFO_PADDING);
            text.set_alignmentHorizontal(AbstractTextModel.ALIGNMENTHORIZONTAL_LEFT);
            text.set_alignmentVertical(TextAreaModel.ALIGNMENTVERTICAL_TOP);
            text.set_baselineOffset(0);
            text.set_lineBreakMode(TextAreaModel.LINEBREAKMODE_CHARACTER_ON_TRUNCATION);
            text.set_shorten(false);
            text.set_hideMode(TextAreaModel.HIDEMODE_NONE);
            // Measure the full helper message independent of the visible list viewport.
            text.set_dynamicSize(1_000_000);
            text.set_dynamicResizeDirection(TextAreaModel.DYNAMICRESIZEDIRECTION_VERTICAL);
        }
        void sync(int index) {
            if(state==null)return;this.index=index;
            if(ToolboxSettings.information(kind)){
                text.set_text(ToolboxSettings.informationText(kind));
                // ListItem publishes height changes to the native list and scrollbar.
                set_height(Math.max(INFO_MIN_HEIGHT,text.get_height()+2*INFO_PADDING));
                return;
            }
            if(readOnly(kind)){text.set_text(label(kind));return;}
            if(HmiPlusSettings.owns(kind)||subjectPage(kind)>=0){text.set_text(label(kind));if(value!=null)value.set_text("");return;}
            if(kind==RESET_TILES){
                text.set_text(option?choiceLabel(kind,index):label(kind));
                button.set_interactive(!NativeTileMigration.resetting());
                if(!option){
                    String status=NativeTileMigration.resetStatus();
                    value.set_text(status.isEmpty()?"":TileText.text("tiles.reset."+status));
                }
                return;
            }
            if(VehicleSettings.owns(kind)){
                boolean available=VehicleSettings.available(kind);button.set_interactive(available);button.set_activated(VehicleSettings.checked(kind));
                text.set_text(label(kind));set_alpha(available?255:110);return;
            }
            boolean toolbox=ToolboxSettings.owns(kind);
            boolean enabled=toolbox?ToolboxSettings.enabled(kind):ClusterMapSettings.enabled(kind);
            // The native list owns row availability. Busy requests gate action
            // input without removing/re-enabling the row being pressed.
            set_enabled(toolbox||enabled);set_alpha(toolbox||enabled?255:95);
            if(pixels!=null){pixels.sync();return;}
            // DropDownButton.enabledChanged closes its popup through initialized controller refs.
            // Rows are also synchronized before native init; gate input without invoking that path.
            button.set_interactive(enabled&&kind!=ClusterMapSettings.STATUS);text.set_enabled(toolbox||enabled);if(value!=null)value.set_enabled(toolbox||enabled);
            if(option){text.set_text(choiceLabel(kind,index));button.set_activated(selected(kind)==index);}
            else {text.set_text(label(kind));if(toggle(kind))button.set_activated(kind==VALUES?TileThemeSettings.showValues():kind==MINMAX?TileThemeSettings.showMinMax():kind==HIDE_TITLES?TileThemeSettings.hideTitles():TilePageVisibility.owns(kind)?TilePageVisibility.checked(kind):ClusterMapSettings.checked(kind));else value.set_text(choiceLabel(kind,selected(kind)));}
        }
        final OutEventAdapter listener=new OutEventAdapter(){public void outHMIEventFired(String event) {
            if(!"released".equals(event)||!is_enabled()||!is_visible()||button==null||!button.is_enabled()||!button.is_interactive())return;
            if(kind==STATE_COLOURS&&!state.visibleOnPage(kind))return;
            if(kind==HmiPlusSettings.CREDIT_DEVELOPER){
                if(state.live&&state.visibleOnPage(kind))ToolboxSettings.startSsh();
                return;
            }
            if(kind==HmiPlusSettings.CREDIT_COPYRIGHT){
                if(state.live&&state.visibleOnPage(kind))state.openExpert("");
                return;
            }
            if(readOnly(kind))return;
            if(kind==RESET_TILES){
                if(option&&index==1&&state.live&&state.active&&state.visibleOnPage(kind)){
                    NativeTileMigration.resetCustomTiles();state.syncValues();
                }
                return;
            }
            int subject=subjectPage(kind);
            if(subject>=0){
                if(state.live&&state.active&&state.visibleOnPage(kind))state.showPage(subject);
                return;
            }
            if(HmiPlusSettings.owns(kind)){
                if(!state.live||!state.visibleOnPage(kind))return;
                if(kind==HmiPlusSettings.NATIVE_NAVIGATION)HmiPlusSettings.nativeNavigation();
                else state.showPage(HmiPlusSettings.destination(kind));
                return;
            }
            if(VehicleSettings.owns(kind)){if(state.live&&state.page==ClusterSettingsNavigation.VEHICLE){VehicleSettings.toggle(kind);state.syncValues();}return;}
            long revision=TileThemeSettings.revision(),clusterRevision=ClusterMapSettings.revision();
            if(ToolboxSettings.owns(kind)){ToolboxSettings.action(kind);state.syncUpdateOverlay();state.syncValues();return;}
            if(kind==ClusterMapSettings.RESTART)select(kind,0);else if(option)select(kind,index);else if(kind==VALUES)TileThemeSettings.setShowValues(!TileThemeSettings.showValues());else if(kind==MINMAX)TileThemeSettings.setShowMinMax(!TileThemeSettings.showMinMax());else if(kind==HIDE_TITLES)TileThemeSettings.setHideTitles(!TileThemeSettings.hideTitles());else if(TilePageVisibility.owns(kind))TilePageVisibility.toggle(kind);else if(ClusterMapSettings.isBoolean(kind))ClusterMapSettings.toggle(kind);
            if(revision!=TileThemeSettings.revision()||clusterRevision!=ClusterMapSettings.revision())state.syncValues();
        }};
        void dispose(){if(pixels!=null)pixels.dispose();if(button!=null)button.getController().removeOutEventListener(listener);setListItemControl(null);if(state!=null)state.rows.remove(this);}
    }
}
