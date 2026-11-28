package com.robertboothby.foxcloud.exporter;

import com.robertboothby.foxcloud.exporter.ConfigurationSource.InverterSummary;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Inverter;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Station;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.TelemetryField;
import com.robertboothby.foxcloud.exporter.util.nio.files.JdkFilesWrapper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ConfigurationDownload {

    private final ConfigurationSource source;

    public ConfigurationDownload(ConfigurationSource source) {
        this.source = source;
    }

    public InstallationConfiguration download() throws IOException, InterruptedException {
        List<InverterSummary> devices = source.listInverters();
        if (devices.isEmpty()) {
            return new InstallationConfiguration(List.of(), List.of());
        }

        List<String> serials = devices.stream().map(InverterSummary::serial).toList();
        Map<String, List<TelemetryField>> telemetry = source.telemetryFields(serials);
        Map<String, Station> stations = new LinkedHashMap<>();
        List<Inverter> inverters = new ArrayList<>();

        for (InverterSummary device : devices) {
            String stationId = device.stationId();
            if (!stationId.isBlank() && !stations.containsKey(stationId)) {
                stations.put(stationId, source.station(stationId));
            }

            inverters.add(new Inverter(device.serial(), stationId, device.model(), device.hasPv(),
                    device.hasBattery(), telemetry.getOrDefault(device.serial(), List.of())));
        }
        return new InstallationConfiguration(new ArrayList<>(stations.values()), inverters);
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        if (args.length > 1) {
            throw new IllegalArgumentException("Usage: ConfigurationDownload [output.csv]");
        }
        Path destination = Path.of(args.length == 0 ? "fox-cloud-configuration.csv" : args[0]);
        InstallationConfiguration configuration;
        try (var client = new FoxCloudClient(System.getenv("FOX_CLOUD_API_KEY"))) {
            configuration = new ConfigurationDownload(client).download();
        }
        new ConfigurationCsv(JdkFilesWrapper.INSTANCE).write(configuration, destination);
        System.out.printf("Wrote configuration for %d inverter(s) to %s%n",
                configuration.inverters().size(), destination.toAbsolutePath());
    }
}
