package moi3.performance;

import java.util.LinkedHashMap;
import java.util.Map;

/** Settings rows derived from the same page identities used by the factory tile views. */
final class TilePageVisibility {
    static final int HEADING=200;
    private static final Map<Integer,NativeTileSpec> ROWS=new LinkedHashMap<>();
    static final String[] TITLES={
        "group.Performance", "page.batteryVoltage", "page.tyrePressures", "page.gearboxOil",
        "page.coolant", "page.oil", null, "page.boost", "page.gMeter", "page.power",
        "page.altitude", "page.steering", "page.compass", "page.hvBattery", "page.electricEnergy",
        "page.yaw", null, null, null, "page.fuelLevel", "page.wheelAngle",
        "page.brakePressure", "page.accelerator", null, null,
        null, null, "page.relativeBoost", null, "page.enginePower",
        "page.absoluteBoost", null, null, "page.realSpeed", "page.torque",
        "page.engineSpeed", "page.shiftLight", "page.shortConsumptionPrimary", "page.shortConsumptionSecondary",
        "page.longConsumptionPrimary", "page.longConsumptionSecondary", "page.analogClock", "page.temperatureSummary", "page.audioVu", "page.audioSpectrum",
        "group.PictureFrame", "group.HmiMonitor", "group.SignalScope", "page.instantConsumption",
        "page.launch100", null, "page.launch60", "page.launch80120", "page.clusterSpeed"
    };

    static {
        for(NativeTileSpec spec:NativeTileSpec.ALL)
            for(int page:spec.visiblePages(0)) ROWS.put(row(spec.kind(page)),spec);
    }

    static String pageTitle(int kind) {
        String key=kind<0||kind>=TITLES.length?null:TITLES[kind];
        return key==null?"":TileText.text("tile."+key);
    }

    private TilePageVisibility(){}
    private static int row(int pageKind){return HEADING+1+pageKind;}
    private static int pageKind(int row){return row-HEADING-1;}
    static boolean owns(int kind){return ROWS.containsKey(kind);}
    static String label(int kind){
        NativeTileSpec spec=ROWS.get(kind);
        int page=pageKind(kind);
        return page==0||page>=PerformancePage.PICTURE_FRAME&&page<=PerformancePage.SIGNAL_SCOPE?pageTitle(page):
            TileText.format("tile.pageRow",spec.displayTitle(),pageTitle(page));
    }
    static boolean checked(int kind){return TileThemeSettings.pageVisible(pageKind(kind));}
    static void toggle(int kind){TileThemeSettings.togglePage(pageKind(kind));}

    static int[] appendRows(int[] settings){
        int[] rows=java.util.Arrays.copyOf(settings,settings.length+1+ROWS.size());
        int index=settings.length;
        rows[index++]=HEADING;
        for(int kind:ROWS.keySet())rows[index++]=kind;
        return rows;
    }
}
