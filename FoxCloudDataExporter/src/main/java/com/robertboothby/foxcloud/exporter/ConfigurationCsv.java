package com.robertboothby.foxcloud.exporter;

import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Inverter;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Station;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.TelemetryField;
import com.robertboothby.foxcloud.exporter.util.nio.files.FilesWrapper;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

public final class ConfigurationCsv {

    private static final TelemetryField EMPTY_FIELD = new TelemetryField("", "", "");

    private final FilesWrapper files;

    public ConfigurationCsv(FilesWrapper files) {
        this.files = files;
    }

    public void write(InstallationConfiguration configuration, Path destination) throws IOException {
        Path output = destination.toAbsolutePath();
        Path temporary = files.createTempFile(output.getParent(), "fox-cloud-configuration-", ".tmp");
        try {
            try (var writer = files.newBufferedWriter(temporary)) {
                writeRows(configuration, writer);
            }
            try {
                files.move(temporary, output, ATOMIC_MOVE, REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                files.move(temporary, output, REPLACE_EXISTING);
            }
        } finally {
            files.deleteIfExists(temporary);
        }
    }

    private static void writeRows(InstallationConfiguration configuration, Writer writer) throws IOException {
        Map<String, Station> stations = new HashMap<>();
        for (Station station : configuration.stations()) {
            stations.put(station.id(), station);
        }

        row(writer, "station_id", "station_name", "time_zone", "inverter_serial", "inverter_model",
                "has_pv", "has_battery", "pv_input", "variable", "unit", "display_name");
        for (Inverter inverter : configuration.inverters()) {
            Station station = stations.get(inverter.stationId());
            if (inverter.fields().isEmpty()) {
                writeField(writer, station, inverter, EMPTY_FIELD);
            }
            for (TelemetryField field : inverter.fields()) {
                writeField(writer, station, inverter, field);
            }
        }
    }

    private static void writeField(Writer writer, Station station, Inverter inverter, TelemetryField field)
            throws IOException {
        var pvInput = field.pvInput();
        row(writer, inverter.stationId(), station == null ? "" : station.name(),
                station == null ? "" : station.timeZone(), inverter.serial(), inverter.model(), inverter.hasPv(),
                inverter.hasBattery(), pvInput.isPresent() ? pvInput.getAsInt() : null,
                field.key(), field.unit(), field.name());
    }

    private static void row(Writer writer, Object... values) throws IOException {
        var line = new StringJoiner(",");
        for (Object value : values) {
            String text = Objects.toString(value, "");
            if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\r') >= 0 || text.indexOf('\n') >= 0) {
                text = '"' + text.replace("\"", "\"\"") + '"';
            }
            line.add(text);
        }
        writer.write(line.toString());
        writer.write("\r\n");
    }
}
