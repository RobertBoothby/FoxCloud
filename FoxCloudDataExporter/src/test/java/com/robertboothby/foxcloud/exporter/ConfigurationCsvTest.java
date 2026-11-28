package com.robertboothby.foxcloud.exporter;

import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Inverter;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.Station;
import com.robertboothby.foxcloud.exporter.InstallationConfiguration.TelemetryField;
import com.robertboothby.foxcloud.exporter.util.nio.files.FilesWrapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.CopyOption;
import java.nio.file.Path;
import java.util.List;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfigurationCsvTest {

    private static final InstallationConfiguration EMPTY_CONFIGURATION =
            new InstallationConfiguration(List.of(), List.of());

    private final Path destination = Path.of("configuration.csv").toAbsolutePath();
    private final Path temporary = destination.resolveSibling("configuration.tmp");

    @Mock
    private FilesWrapper files;

    @BeforeEach
    void configureTemporaryFile() throws IOException {
        when(files.createTempFile(destination.getParent(), "fox-cloud-configuration-", ".tmp"))
                .thenReturn(temporary);
    }

    @Test
    void rendersCsvAndPublishesItAtomically() throws IOException {
        var output = new StringWriter();
        when(files.newBufferedWriter(temporary)).thenReturn(new BufferedWriter(output));
        var csv = new ConfigurationCsv(files);
        var station = new Station("site-1", "Home, \"Roof\"\nEast", "Europe/London");
        var online = new Inverter("inverter-1", station.id(), "Model X", true, false, List.of(
                new TelemetryField("pv2Volt", "V", "PV2 voltage"),
                new TelemetryField("pvPower", "kW", "Total PV power")));
        var offline = new Inverter("inverter-2", "", "Model Y", true, null, List.of());

        csv.write(new InstallationConfiguration(List.of(station), List.of(online, offline)), destination);

        assertEquals("station_id,station_name,time_zone,inverter_serial,inverter_model,"
                        + "has_pv,has_battery,pv_input,variable,unit,display_name\r\n"
                        + "site-1,\"Home, \"\"Roof\"\"\nEast\",Europe/London,inverter-1,Model X,true,false,2,pv2Volt,V,PV2 voltage\r\n"
                        + "site-1,\"Home, \"\"Roof\"\"\nEast\",Europe/London,inverter-1,Model X,true,false,,pvPower,kW,Total PV power\r\n"
                        + ",,,inverter-2,Model Y,true,,,,,\r\n",
                output.toString());
        var operations = inOrder(files);
        operations.verify(files).newBufferedWriter(temporary);
        operations.verify(files).move(temporary, destination, ATOMIC_MOVE, REPLACE_EXISTING);
        operations.verify(files).deleteIfExists(temporary);
    }

    @Test
    void fallsBackToReplacingTheDestinationWhenAtomicMoveIsUnsupported() throws IOException {
        when(files.newBufferedWriter(temporary)).thenReturn(new BufferedWriter(new StringWriter()));
        when(files.move(temporary, destination, ATOMIC_MOVE, REPLACE_EXISTING))
                .thenThrow(new AtomicMoveNotSupportedException(temporary.toString(), destination.toString(), "test"));

        new ConfigurationCsv(files).write(EMPTY_CONFIGURATION, destination);

        var operations = inOrder(files);
        operations.verify(files).move(temporary, destination, ATOMIC_MOVE, REPLACE_EXISTING);
        operations.verify(files).move(temporary, destination, REPLACE_EXISTING);
        operations.verify(files).deleteIfExists(temporary);
    }

    @Test
    void cleansUpTheTemporaryFileWithoutPublishingWhenWritingFails() throws IOException {
        var failure = new IOException("Interrupted write");
        var failingWriter = new BufferedWriter(new StringWriter()) {
            @Override
            public void write(String text, int offset, int length) throws IOException {
                throw failure;
            }
        };
        when(files.newBufferedWriter(temporary)).thenReturn(failingWriter);

        assertSame(failure, assertThrows(IOException.class,
                () -> new ConfigurationCsv(files).write(EMPTY_CONFIGURATION, destination)));

        verify(files, never()).move(eq(temporary), eq(destination), any(CopyOption[].class));
        verify(files).deleteIfExists(temporary);
    }

    @Test
    void propagatesOtherMoveFailuresAndStillCleansUp() throws IOException {
        var failure = new IOException("Destination unavailable");
        when(files.newBufferedWriter(temporary)).thenReturn(new BufferedWriter(new StringWriter()));
        when(files.move(temporary, destination, ATOMIC_MOVE, REPLACE_EXISTING)).thenThrow(failure);

        assertSame(failure, assertThrows(IOException.class,
                () -> new ConfigurationCsv(files).write(EMPTY_CONFIGURATION, destination)));

        verify(files, never()).move(temporary, destination, REPLACE_EXISTING);
        verify(files).deleteIfExists(temporary);
    }
}
