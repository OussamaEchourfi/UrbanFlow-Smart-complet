package com.urbanflow.trafficdata.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.urbanflow.trafficdata.client.RoadNetworkClient;
import com.urbanflow.trafficdata.client.RoadNetworkClient.SensorStatus;
import com.urbanflow.trafficdata.config.DataProperties;
import com.urbanflow.trafficdata.dto.ImportResponse;
import com.urbanflow.trafficdata.entity.FileFormat;
import com.urbanflow.trafficdata.entity.ImportJob;
import com.urbanflow.trafficdata.entity.ImportStatus;
import com.urbanflow.trafficdata.exception.ServiceUnavailableException;
import com.urbanflow.trafficdata.mapper.ImportJobMapper;
import com.urbanflow.trafficdata.repository.ImportJobRepository;
import com.urbanflow.trafficdata.repository.ImportRejectionRepository;
import com.urbanflow.trafficdata.repository.ObservationBulkWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class ImportServiceTest {

    @Mock
    private RoadNetworkClient roadNetworkClient;

    @Mock
    private ObservationBulkWriter bulkWriter;

    @Mock
    private ImportJobTxService jobTxService;

    @Mock
    private ImportJobRepository importJobRepository;

    @Mock
    private ImportRejectionRepository importRejectionRepository;

    private ImportService importService;

    @BeforeEach
    void setUp() {
        DataProperties props = new DataProperties();
        ObservationFileParser parser = new ObservationFileParser();
        ObservationValidator validator = new ObservationValidator(props);
        ImportJobMapper mapper = new ImportJobMapper();

        importService = new ImportService(
                parser,
                validator,
                roadNetworkClient,
                bulkWriter,
                jobTxService,
                importJobRepository,
                importRejectionRepository,
                mapper,
                props
        );
    }

    @Test
    void shouldRejectUnknownSensorsAndMaintainCounterInvariant() {
        String csv = """
                sensorId,timestamp,speed
                1,2012-05-01T00:00:00Z,60.0
                1,2012-05-01T00:05:00Z,61.0
                9999,2012-05-01T00:00:00Z,55.0
                1,2012-05-01T00:10:00Z,0
                """;
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "sample.csv",
                "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)
        );

        ImportJob running = new ImportJob("sample.csv", FileFormat.CSV, ImportStatus.RUNNING, Instant.now());
        running.setId(42L);
        when(jobTxService.createRunningJob("sample.csv", FileFormat.CSV)).thenReturn(running);

        when(roadNetworkClient.checkSensor(1L)).thenReturn(SensorStatus.ACTIVE);
        when(roadNetworkClient.checkSensor(9999L)).thenReturn(SensorStatus.NOT_FOUND);

        // Sur les 2 lignes valides envoyées au writer, simule 1 insérée et 1 doublon déjà en base
        when(bulkWriter.writeBatch(eq(42L), anyList())).thenAnswer(inv -> {
            List<?> batch = inv.getArgument(1);
            assertEquals(2, batch.size());
            return 1;
        });

        when(jobTxService.markCompleted(eq(42L), anyInt(), anyInt(), anyInt())).thenAnswer(inv -> {
            int total = inv.getArgument(1);
            int imported = inv.getArgument(2);
            int rejected = inv.getArgument(3);
            running.setStatus(ImportStatus.COMPLETED);
            running.setTotalRows(total);
            running.setImportedRows(imported);
            running.setRejectedRows(rejected);
            running.setFinishedAt(Instant.now());
            return running;
        });

        ImportResponse response = importService.importObservations(file, "CSV");

        // Capteur 1 vérifié une seule fois malgré plusieurs lignes
        verify(roadNetworkClient, times(1)).checkSensor(1L);
        verify(roadNetworkClient, times(1)).checkSensor(9999L);

        assertEquals(ImportStatus.COMPLETED, response.status());
        assertEquals(4, response.totalRows());
        assertEquals(1, response.importedRows());
        assertEquals(3, response.rejectedRows());
        assertEquals(response.totalRows(), response.importedRows() + response.rejectedRows());
    }

    @Test
    void shouldMarkJobFailedAndThrow503WhenRoadNetworkIsUnavailable() {
        String csv = """
                sensorId,timestamp,speed
                1,2012-05-01T00:00:00Z,60.0
                """;
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "sample.csv",
                "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)
        );

        ImportJob running = new ImportJob("sample.csv", FileFormat.CSV, ImportStatus.RUNNING, Instant.now());
        running.setId(77L);
        when(jobTxService.createRunningJob("sample.csv", FileFormat.CSV)).thenReturn(running);
        when(roadNetworkClient.checkSensor(1L))
                .thenThrow(new ServiceUnavailableException("ROAD_NETWORK_UNAVAILABLE", "road-network down"));

        ServiceUnavailableException ex = assertThrows(
                ServiceUnavailableException.class,
                () -> importService.importObservations(file, "CSV")
        );

        assertEquals("ROAD_NETWORK_UNAVAILABLE", ex.getCode());
        verify(jobTxService, times(1)).markFailed(eq(77L), anyInt(), anyInt(), anyInt());
        verify(bulkWriter, times(0)).writeBatch(anyLong(), any());
    }
}
