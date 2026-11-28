package com.robertboothby.foxcloud.exporter;

import java.util.List;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/** Account equipment and the telemetry fields reported for each inverter. */
public record InstallationConfiguration(List<Station> stations, List<Inverter> inverters) {

    public InstallationConfiguration {
        stations = List.copyOf(stations);
        inverters = List.copyOf(inverters);
    }

    public record Station(String id, String name, String timeZone) {
    }

    public record Inverter(String serial, String stationId, String model, Boolean hasPv,
                           Boolean hasBattery, List<TelemetryField> fields) {

        public Inverter {
            fields = List.copyOf(fields);
        }

        /** The numbered PV channels present in the device's reported field names. */
        public List<Integer> pvInputs() {
            return fields.stream()
                    .flatMapToInt(field -> field.pvInput().stream())
                    .distinct()
                    .sorted()
                    .boxed()
                    .toList();
        }
    }

    public record TelemetryField(String key, String unit, String name) {

        private static final Pattern PV_INPUT = Pattern.compile("pv([1-9][0-9]*)(Volt|Current|Power)");

        public OptionalInt pvInput() {
            var match = PV_INPUT.matcher(key);
            return match.matches() ? OptionalInt.of(Integer.parseInt(match.group(1))) : OptionalInt.empty();
        }
    }
}
