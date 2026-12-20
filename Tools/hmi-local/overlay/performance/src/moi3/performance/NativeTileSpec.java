package moi3.performance;

/** Stable factory identities and page order; former aliases are decoded only by saved-selection migration. */
final class NativeTileSpec {
    private static final int RETIRED=-1;
    static final NativeTileSpec[] ALL={
        new NativeTileSpec("Performance",7,8,9,21,22,RETIRED,RETIRED,27,RETIRED,29,30,RETIRED,RETIRED,
            VehicleReadings.ENGINE_SPEED,VehicleReadings.SHIFT_LIGHT),
        new NativeTileSpec("Electrical",1,13,14),
        new NativeTileSpec("Tyres",2),
        new NativeTileSpec("Temperatures",3,4,5,RETIRED,PerformancePage.TEMPERATURE_SUMMARY),
        new NativeTileSpec("Offroad",10,11,12,15,20),
        new NativeTileSpec("Vehicle","Car",RETIRED,RETIRED,19,RETIRED,VehicleReadings.REAL_SPEED,VehicleReadings.CAR_TORQUE,
            VehicleReadings.SHORT_CONSUMPTION_PRIMARY,VehicleReadings.SHORT_CONSUMPTION_SECONDARY,
            VehicleReadings.LONG_CONSUMPTION_PRIMARY,VehicleReadings.LONG_CONSUMPTION_SECONDARY,VehicleReadings.CLUSTER_SPEED,VehicleReadings.INSTANT_CONSUMPTION),
        new NativeTileSpec("Time",PerformancePage.ANALOG_CLOCK),
        new NativeTileSpec("Visualizer",PerformancePage.AUDIO_VU,PerformancePage.AUDIO_SPECTRUM),
        new NativeTileSpec("PictureFrame","Picture Frame",PerformancePage.PICTURE_FRAME),
        new NativeTileSpec("HmiMonitor","HMI Monitor",PerformancePage.HMI_MONITOR),
        new NativeTileSpec("SignalScope","Signal Scope",PerformancePage.SIGNAL_SCOPE),
        new NativeTileSpec("LaunchTimer","Launch timer",LaunchTimer.PAGE_0_100,LaunchTimer.PAGE_0_60,LaunchTimer.PAGE_80_120)
    };
    // label/app are released identities; title can change without changing stored CIO IDs.
    final String label,title,app;private final int[] pages;
    private NativeTileSpec(String label,int... pages){this(label,label,pages);}
    private NativeTileSpec(String label,String title,int... pages){this.label=label;this.title=title;this.app="SEAT-Factory"+label+"Tile";this.pages=pages;}
    static NativeTileSpec forApp(String app){for(NativeTileSpec spec:ALL)if(spec.app.equals(app))return spec;throw new IllegalArgumentException("Unknown native tile: "+app);}
    static NativeTileSpec forLabel(String label){if("Energy".equals(label))label="Electrical";for(NativeTileSpec spec:ALL)if(spec.label.equals(label)||spec.title.equals(label))return spec;throw new IllegalArgumentException("Unknown native tile: "+label);}
    String displayTitle(){return TileText.text("tile.group."+label);}
    int count(){return pages.length;}
    int kind(int index){return pages[index];}
    // Retired slots preserve the positions persisted by older releases.
    int[] visiblePages(long hidden){
        int[] visible=new int[pages.length];
        int count=0;
        for(int page=0;page<pages.length;page++)
            if(pages[page]!=RETIRED&&(hidden & (1L << pages[page]))==0)visible[count++]=page;
        return java.util.Arrays.copyOf(visible,count);
    }
    boolean hasVisiblePages(){
        long hidden=TileThemeSettings.hiddenPages();
        for(int kind:pages)if(kind!=RETIRED&&(hidden & (1L << kind))==0)return true;
        return false;
    }
    int normalize(int page){return page>=0&&page<pages.length?page:0;}
    String key(int slot){return app+"_"+slot;}
    String prefix(int slot){return "tile."+label+".slot."+slot+".";}
}
