package moi3.performance;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** Vehicle readings suited to time traces, with the same conversions as the custom tile pages. */
final class SignalScopeReadings {
    static final String DEFAULT_FIRST = "engine-speed";
    static final String DEFAULT_SECOND = "boost-pressure";
    private static final List<Signal> CATALOG = catalog();
    private static final Map<String, Signal> BY_ID = byId();

    private SignalScopeReadings() {}

    static int size() { return CATALOG.size(); }
    static Signal at(int index) { return CATALOG.get(index); }
    static Signal find(String id) { return BY_ID.get(id); }
    static int index(String id) { return CATALOG.indexOf(find(id)); }

    static Set<String> demand(String first, String second) {
        Set<String> ids = new LinkedHashSet<>();
        for (String id : new String[]{first, second}) {
            Signal signal = find(id);
            if (signal != null) ids.addAll(signal.feedIds);
        }
        return ids;
    }

    private static Map<String, Signal> byId() {
        Map<String, Signal> signals = new LinkedHashMap<>();
        for (Signal signal : CATALOG) signals.put(signal.id, signal);
        return signals;
    }

    private static List<Signal> catalog() {
        List<Signal> signals = new ArrayList<>();
        signals.add(vehicle(DEFAULT_FIRST, "engineSpeed", VehicleReadings.ENGINE_SPEED,
            Collections.singletonList("rpm"), feed -> "rpm"));
        signals.add(actualGear());
        signals.add(sport(DEFAULT_SECOND, "boost", 7, "sport.pressure"));
        signals.add(sport("g-meter", "gMeter", 8, "accel.lateral", "accel.longitudinal"));
        signals.add(acceleration("lateral-acceleration", "lateralAcceleration", "accel.lateral"));
        signals.add(acceleration("longitudinal-acceleration", "longitudinalAcceleration", "accel.longitudinal"));
        signals.add(sport("power", "power", 9, "sport.power"));
        signals.add(vehicle("brake-pressure", "brakePressure", VehicleReadings.BRAKE));
        signals.add(vehicle("accelerator", "accelerator", VehicleReadings.ACCELERATOR));
        signals.add(vehicle("relative-boost", "relativeBoost", VehicleReadings.RSI_REL_BOOST));
        signals.add(vehicle("engine-power", "enginePower", VehicleReadings.RSI_POWER));
        signals.add(vehicle("absolute-boost", "absoluteBoost", VehicleReadings.RSI_ABS_BOOST));

        signals.add(vehicle("battery-voltage", "batteryVoltage", 1,
            VehicleReadings.demand(1), VehicleReadings::voltageSignal));
        signals.add(vehicle("electric-energy", "electricEnergy", VehicleReadings.ELECTRIC));
        signals.add(vehicle("current-fuel-consumption", "currentFuelConsumption", VehicleReadings.CURRENT_CONSUMPTION_PRIMARY));

        signals.add(temperature("gearbox-oil", pageLabel("gearboxOil"), "gearbox"));
        signals.add(temperature("coolant", pageLabel("coolant"), "coolant"));
        signals.add(temperature("oil", pageLabel("oil"), "oil"));

        signals.add(sport("altitude", "altitude", 10, "altitude"));
        signals.add(sport("steering-angle", "steering", 11, "steeringWheelAngle"));
        signals.add(sport("heading", "compass", 12, "heading"));
        signals.add(vehicle("yaw-rate", "yaw", VehicleReadings.YAW));
        signals.add(vehicle("wheel-angle", "wheelAngle", VehicleReadings.WHEEL));

        signals.add(vehicle("road-speed", "realSpeed", VehicleReadings.REAL_SPEED));
        signals.add(vehicle("cluster-speed", "clusterSpeed", VehicleReadings.CLUSTER_SPEED));
        signals.add(vehicle("drive-torque", "torque", VehicleReadings.CAR_TORQUE,
            VehicleReadings.demand(VehicleReadings.CAR_TORQUE), VehicleReadings::torqueSignal));
        return Collections.unmodifiableList(signals);
    }

    private static Supplier<String> pageLabel(String key) {
        return () -> TileText.text("tile.page." + key);
    }

    private static Signal vehicle(String id, String label, int kind) {
        List<String> ids = VehicleReadings.demand(kind);
        return vehicle(id, label, kind, ids, feed -> ids.get(0));
    }

    private static Signal vehicle(String id, String label, int kind, List<String> ids,
                                  Function<Map<?, ?>, String> source) {
        return new Signal(id, pageLabel(label), ids, feed -> {
            String feedId = source.apply(feed);
            if (!fresh(feed, feedId)) return null;
            VehicleReadings.Dial reading = VehicleReadings.dial(feed, kind);
            if (!reading.valid) return null;
            String unit = reading.unit;
            if ("Normalized".equals(unit)) unit = TileText.text("tile.vehicle.normalized");
            else if ("Norm. sample".equals(unit)) unit = TileText.text("tile.vehicle.normalizedSample");
            return new Reading(feedId, reading.text, unit, reading.value);
        });
    }

    private static Signal sport(String id, String label, int kind, String... ids) {
        return new Signal(id, pageLabel(label), Arrays.asList(ids), feed -> {
            for (String feedId : ids) if (!fresh(feed, feedId)) return null;
            DialTileReadings reading = DialTileReadings.read(feed, kind, false);
            return reading.valid && (kind != 11 || Math.abs(reading.value) <= 800)
                ? new Reading(ids[0], reading.text, reading.unit, reading.value) : null;
        });
    }

    private static Signal actualGear() {
        String feedId = VehicleReadings.CURRENT_GEAR_SIGNAL;
        return new Signal("actual-gear", pageLabel("actualGear"), Collections.singletonList(feedId), feed -> {
            Integer gear = VehicleReadings.currentGear(feed);
            return gear == null ? null : new Reading(feedId, gear.toString(), "", gear);
        });
    }

    private static Signal acceleration(String id, String label, String feedId) {
        return new Signal(id, pageLabel(label), Collections.singletonList(feedId), feed -> {
            DialTileReadings reading = DialTileReadings.accelerationAxis(feed, feedId);
            return reading.valid ? new Reading(feedId, reading.text, reading.unit, reading.value) : null;
        });
    }

    private static Signal temperature(String id, Supplier<String> label, String feedId) {
        return new Signal(id, label, Collections.singletonList(feedId), feed ->
            fresh(feed, feedId) ? Reading.parse(feedId, PerformanceValues.temperature(feed, feedId),
                PerformanceValues.temperatureUnit(feed)) : null);
    }

    private static String field(Map<?, ?> feed, String key) {
        Object value = feed.get(key);
        return value instanceof String ? (String) value : "";
    }

    private static boolean fresh(Map<?, ?> feed, String id) {
        return id != null && "VALID".equals(field(feed, id + ".state")) && VehicleReadings.usable(feed, id) != null;
    }

    static final class Signal {
        final String id;
        private final Supplier<String> label;
        private final List<String> feedIds;
        private final Function<Map<?, ?>, Reading> reader;

        private Signal(String id, Supplier<String> label, List<String> feedIds, Function<Map<?, ?>, Reading> reader) {
            this.id = id;
            this.label = label;
            this.feedIds = feedIds;
            this.reader = reader;
        }

        String label() { return label.get(); }
        Reading read(Map<?, ?> feed) {
            // Use the feed's retained raw value with the current display units and
            // the same validity, conversion and source selection as live samples.
            Map<Object, Object> held = null;
            for (String id : feedIds) {
                String key = id + ".state";
                String state = field(feed, key);
                if ("LAST KNOWN".equals(state) || "STALE".equals(state)) {
                    if (held == null) held = new LinkedHashMap<>(feed);
                    held.put(key, "VALID");
                }
            }
            return reader.apply(held == null ? feed : held);
        }
    }

    static final class Reading {
        final String source, text, unit;
        final double value;

        private Reading(String source, String text, String unit, double value) {
            this.source = source;
            this.text = text;
            this.unit = unit;
            this.value = value;
        }

        String display() { return unit.isEmpty() ? text : text + " " + unit; }

        static Reading parse(String source, String text, String unit) {
            try {
                double value = Double.parseDouble(text);
                return Double.isFinite(value) ? new Reading(source, text, unit, value) : null;
            } catch (NumberFormatException unavailable) {
                return null;
            }
        }
    }
}
