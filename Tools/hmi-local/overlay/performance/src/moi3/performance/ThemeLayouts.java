package moi3.performance;

/**
 * Which themed layout a tile page uses. The theme is keyed by the page kind, and every dial kind whose gauge is a
 * scalar or steering style gauge in ThemeRegistry gets the scalar layout without being listed here, so a new dial page
 * that registers a gauge inherits the Ring and Bars treatment automatically.
 */
final class ThemeLayouts {
    private ThemeLayouts() {
    }

    /** ThemeData layout id for a kind, or -1 when the kind keeps its look (text pages, chrome-only pages). */
    static int layoutOf(int kind) {
        switch (kind) {
            case 0: case 6: case 16: case 17: case 18: case PerformancePage.PICTURE_FRAME: case PerformancePage.SIGNAL_SCOPE:
                return -1;
            case 2: return ThemeData.TYRES;
            case 3: case 4: case 5: return ThemeData.TEMPERATURE;
            case 8: return ThemeData.GMETER;
            case 10: return ThemeData.ALTITUDE;
            case 12: return ThemeData.COMPASS;
            case VehicleReadings.FUEL: return ThemeData.ROWS2;
            case VehicleReadings.SHIFT_LIGHT: return ThemeData.SHIFT;
            case PerformancePage.ANALOG_CLOCK: return ThemeData.CLOCK;
            case PerformancePage.TEMPERATURE_SUMMARY: return ThemeData.ROWS3;
            case PerformancePage.AUDIO_VU: return ThemeData.VU;
            case PerformancePage.AUDIO_SPECTRUM: return ThemeData.SPECTRUM;
            case PerformancePage.HMI_MONITOR: return ThemeData.MONITOR;
            case LaunchTimer.PAGE_0_100: case LaunchTimer.PAGE_0_60: case LaunchTimer.PAGE_80_120: return ThemeData.LAUNCH;
            default:
                String gauge = ThemeRegistry.gauge(kind);
                if (gauge == null || kind < 0) return -1;
                String type = VectorDial.classOf(gauge);
                return "scalar".equals(type) || "steering".equals(type) ? ThemeData.SCALAR : -1;
        }
    }

    /**
     * Ring on a dial face: the Ring theme with a dial face chosen in the settings draws its ring on the standard dial of a
     * single-value dial page (temperatures and the scalar gauges), inside the printed ticks. Everything else keeps the plain Ring:
     * the steering style gauges, pages of several values and other instruments. The G-meter, Shift light and Clock use
     * their own artwork and scales in ThemePanel. vectorDial says the page has a dial drawn by VectorInstrumentsUI.
     */
    static boolean faceMode(int theme, int kind, DialFace face, boolean vectorDial) {
        if (theme != TileThemeSettings.THEME_RING || !vectorDial || face == null || face == DialFace.BLANK || kind < 0) return false;
        int layout = layoutOf(kind);
        if (layout == ThemeData.TEMPERATURE) return true;
        if (layout != ThemeData.SCALAR) return false;
        String gauge = ThemeRegistry.gauge(kind);
        return gauge != null && "scalar".equals(VectorDial.classOf(gauge));
    }

    static boolean instrumentFace(int kind) {
        int layout = layoutOf(kind);
        return layout == ThemeData.GMETER || layout == ThemeData.SHIFT || layout == ThemeData.CLOCK;
    }

    static boolean supports(int kind) {
        return layoutOf(kind) >= 0;
    }
}
