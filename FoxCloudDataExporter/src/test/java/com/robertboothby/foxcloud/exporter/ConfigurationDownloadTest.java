package com.robertboothby.foxcloud.exporter;

import com.robertboothby.foxcloud.exporter.ConfigurationSource.InverterSummary;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Station;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.TelemetryField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfigurationDownloadTest {

    @Mock
    private ConfigurationSource source;

    @Test
    void joinsTelemetryToItsInverterAndLoadsASharedStationOnce() throws Exception {
        var station = new Station("station-a", "Example", "Europe/London");
        var fields = List.of(
                new TelemetryField("pv3Power", "kW", "PV3 power"),
                new TelemetryField("pv1Volt", "V", "PV1 voltage"),
                new TelemetryField("pvPower", "kW", "Total PV power"));
        when(source.listInverters()).thenReturn(List.of(
                new InverterSummary("inverter-a", station.id(), "Model X", true, false),
                new InverterSummary("inverter-b", station.id(), "Model Y", true, true),
                new InverterSummary("inverter-c", "", "Model Z", true, null)));
        when(source.telemetryFields(List.of("inverter-a", "inverter-b", "inverter-c")))
                .thenReturn(Map.of("inverter-a", fields));
        when(source.station(station.id())).thenReturn(station);

        InstallationConfiguration configuration = new ConfigurationDownload(source).download();

        assertEquals(List.of(station), configuration.stations());
        assertEquals(List.of("inverter-a", "inverter-b", "inverter-c"),
                configuration.inverters().stream().map(InstallationConfiguration.Inverter::serial).toList());
        assertEquals(fields, configuration.inverters().getFirst().fields());
        assertEquals(List.of(1, 3), configuration.inverters().getFirst().pvInputs());
        assertTrue(configuration.inverters().get(1).fields().isEmpty());
        assertEquals("", configuration.inverters().get(2).stationId());
        verify(source).station(station.id());
    }

    @Test
    void returnsAnEmptyConfigurationWithoutFurtherLookupsWhenNoInvertersAreListed() throws Exception {
        when(source.listInverters()).thenReturn(List.of());

        InstallationConfiguration configuration = new ConfigurationDownload(source).download();

        assertEquals(new InstallationConfiguration(List.of(), List.of()), configuration);
        verify(source).listInverters();
        verifyNoMoreInteractions(source);
    }

    @Test
    void propagatesAFailedTelemetryLookup() throws Exception {
        when(source.listInverters()).thenReturn(List.of(
                new InverterSummary("inverter-a", "station-a", "Model X", true, false)));
        var failure = new IOException("Telemetry unavailable");
        when(source.telemetryFields(List.of("inverter-a"))).thenThrow(failure);

        var downloader = new ConfigurationDownload(source);

        assertSame(failure, assertThrows(IOException.class, downloader::download));
    }
}
