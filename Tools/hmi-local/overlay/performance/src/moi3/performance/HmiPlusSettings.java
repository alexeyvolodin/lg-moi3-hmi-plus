package moi3.performance;

import static moi3.performance.TileText.text;

/** The single HMI+ home and its native category rows. */
public final class HmiPlusSettings {
    static final int DISPLAY=500,MAPS=501,VEHICLE=502,UPDATES=503,NATIVE_NAVIGATION=504,CREDITS=506;
    static final int CREDIT_DEVELOPER=520,CREDIT_CO_DEVELOPER=521,CREDIT_THANKS=522,CREDIT_DISTRIBUTION=523,CREDIT_COPYRIGHT=524,CREDIT_NO_THANKS=525;
    static final int CREDIT_POLISH=526,CREDIT_PORTUGUESE=527,CREDIT_DFERRANDIZMONT=528,CREDIT_FRENCH=529;
    static final int CREDIT_PURCHASE_WARNING=530,CREDIT_CARPLAY=531;
    private HmiPlusSettings(){}
    // Optional modules use this marker to keep their authored preferences in the hub.
    public static boolean consolidated(){return true;}
    static boolean owns(int kind){return kind>=DISPLAY&&kind<=NATIVE_NAVIGATION||kind==CREDITS;}
    static boolean creditInformation(int kind){return kind>=CREDIT_DEVELOPER&&kind<=CREDIT_CARPLAY;}
    static boolean creditNote(int kind){return kind>=CREDIT_DISTRIBUTION&&kind<=CREDIT_COPYRIGHT||kind==CREDIT_PURCHASE_WARNING;}
    static int[] creditRows(){return new int[]{CREDIT_DEVELOPER,CREDIT_CO_DEVELOPER,CREDIT_CARPLAY,CREDIT_DFERRANDIZMONT,CREDIT_FRENCH,CREDIT_POLISH,CREDIT_PORTUGUESE,
        CREDIT_THANKS,CREDIT_NO_THANKS,CREDIT_DISTRIBUTION,CREDIT_PURCHASE_WARNING,CREDIT_COPYRIGHT};}
    static int[] kinds(){
        try{
            Class.forName("LocalScreens").getMethod("requestNavCustomization");
            return new int[]{DISPLAY,MAPS,VEHICLE,UPDATES,NATIVE_NAVIGATION,CREDITS};
        }catch(ReflectiveOperationException absent){
            return new int[]{DISPLAY,MAPS,VEHICLE,UPDATES,CREDITS};
        }
    }
    static NativeExpertMenu.Model expertMenu(){
        try{return (NativeExpertMenu.Model)Class.forName("moi3.expert.ExpertScreens").getMethod("createMenu").invoke(null);}
        catch(ClassNotFoundException absent){return null;}
        catch(ReflectiveOperationException|LinkageError failure){System.err.println("[EXPERT SETTINGS] "+failure);return null;}
    }
    static String label(int kind){
        switch(kind){
            case DISPLAY:return text("settings.display");
            case MAPS:return text("settings.maps");
            case VEHICLE:return text("settings.vehicle");
            case UPDATES:return text("settings.updates");
            case CREDITS:return text("settings.credits");
            case CREDIT_DEVELOPER:return text("credits.developer");
            case CREDIT_CO_DEVELOPER:return text("credits.coDeveloper");
            case CREDIT_CARPLAY:return text("credits.carplay");
            case CREDIT_DFERRANDIZMONT:return text("credits.dferrandizmont");
            case CREDIT_FRENCH:return text("credits.french");
            case CREDIT_POLISH:return text("credits.polish");
            case CREDIT_PORTUGUESE:return text("credits.portuguese");
            case CREDIT_THANKS:return text("credits.thanks");
            case CREDIT_NO_THANKS:return text("credits.noThanks");
            case CREDIT_DISTRIBUTION:return text("credits.distribution");
            case CREDIT_PURCHASE_WARNING:return text("credits.purchaseWarning");
            case CREDIT_COPYRIGHT:return text("credits.copyright");
            default:return text("settings.mapCustomization");
        }
    }
    static int destination(int kind){return kind==CREDITS?ClusterSettingsNavigation.CREDITS:kind==DISPLAY?ClusterSettingsNavigation.TILES:kind==MAPS?ClusterSettingsNavigation.CLUSTER:kind==VEHICLE?ClusterSettingsNavigation.VEHICLE:ClusterSettingsNavigation.TOOLBOX;}
    static String title(int page){return page==ClusterSettingsNavigation.CREDITS?label(CREDITS):page==ClusterSettingsNavigation.HOME?"HMI+":label(page==ClusterSettingsNavigation.TILES?DISPLAY:page==ClusterSettingsNavigation.CLUSTER?MAPS:page==ClusterSettingsNavigation.VEHICLE?VEHICLE:UPDATES);}
    static void nativeNavigation(){
        try{Class.forName("LocalScreens").getMethod("requestNavCustomization").invoke(null);}
        catch(ReflectiveOperationException failure){System.err.println("[LOCAL NAV CUSTOMIZATION] "+failure);}
    }
    public static boolean showExpertMenu(String group){return TileSettingsPanel.openExpert(group);}
    public static void closeExpertMenu(){TileSettingsPanel.closeExpert();}
    public static boolean mainSettingsActive(){return ClusterSettingsNavigation.active();}
    public static boolean systemSettingsActive(){return mainSettingsActive()||TileSettingsPanel.active();}
    public static boolean showHomeForExpert(){return ClusterSettingsNavigation.showHome();}
}
