package com.robertboothby.foxcloud.exporter;

import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Station;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.TelemetryField;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Supplies the equipment inventory and field metadata used for configuration discovery. */
public interface ConfigurationSource {

    List<InverterSummary> listInverters() throws IOException, InterruptedException;

    Station station(String id) throws IOException, InterruptedException;

    /** Returns the fields by inverter serial. Inverters without telemetry can be omitted. */
    Map<String, List<TelemetryField>> telemetryFields(List<String> serials) throws IOException, InterruptedException;

    record InverterSummary(String serial, String stationId, String model, Boolean hasPv, Boolean hasBattery) {
    }
}
