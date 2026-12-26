package com.urbanflow.trafficforecast.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.urbanflow.trafficforecast.client.InferenceClient;
import com.urbanflow.trafficforecast.client.InferenceClient.InferencePredictResponse;
import com.urbanflow.trafficforecast.client.RoadNetworkClient;
import com.urbanflow.trafficforecast.client.RoadNetworkClient.SensorDto;
import com.urbanflow.trafficforecast.client.TrafficDataClient;
import com.urbanflow.trafficforecast.client.TrafficDataClient.SummaryDto;
import com.urbanflow.trafficforecast.client.TrafficDataClient.WindowDto;
import com.urbanflow.trafficforecast.config.ForecastProperties;
import com.urbanflow.trafficforecast.dto.PredictionRequest;
import com.urbanflow.trafficforecast.dto.PredictionResponse;
import com.urbanflow.trafficforecast.entity.ModelType;
import com.urbanflow.trafficforecast.entity.PredictedValue;
import com.urbanflow.trafficforecast.entity.Prediction;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import com.urbanflow.trafficforecast.exception.BadRequestException;
import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.exception.InferenceModelNotLoadedException;
import com.urbanflow.trafficforecast.exception.InferenceTimeoutException;
import com.urbanflow.trafficforecast.exception.ResourceNotFoundException;
import com.urbanflow.trafficforecast.exception.ServiceUnavailableException;
import com.urbanflow.trafficforecast.mapper.PredictionMapper;
import com.urbanflow.trafficforecast.service.PredictionArchiveService.PredictedPointDraft;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PredictionServiceTest {

    @Mock
    private RoadNetworkClient roadNetworkClient;

    @Mock
    private TrafficDataClient trafficDataClient;

    @Mock
    private InferenceClient inferenceClient;

    @Mock
    private PredictionArchiveService archiveService;

    private PredictionService predictionService;

    @BeforeEach
    void setUp() {
        ForecastProperties props = new ForecastProperties();
        PredictionMapper mapper = new PredictionMapper(props);
        predictionService = new PredictionService(
                roadNetworkClient,
                trafficDataClient,
                inferenceClient,
                archiveService,
                mapper,
                props
        );
    }

    @Test
    void shouldExtractCorrectSensorColumnAndComputeTargetTimes() {
        Instant refTime = Instant.parse("2012-06-07T13:30:00Z");
        when(roadNetworkClient.verifyActiveSensor(3L)).thenReturn(new SensorDto(3L, 20, "Sensor 20", true));
        when(trafficDataClient.getWindow(48, refTime)).thenReturn(buildValidWindow(refTime));

        // Valeurs distinctes par colonne et par horizon : pred[h][col] = 100*(h+1) + col
        double[][] aiMatrix = new double[3][50];
        for (int h = 0; h < 3; h++) {
            for (int c = 0; c < 50; c++) {
                aiMatrix[h][c] = 100.0 * (h + 1) + c;
            }
        }
        when(inferenceClient.predict(eq("GCN_LSTM"), any()))
                .thenReturn(new InferencePredictResponse("GCN_LSTM", "L48-4244d156", List.of(5, 10, 15), aiMatrix, 42.5));

        when(archiveService.archiveSuccess(
                eq(3L), eq(ModelType.GCN_LSTM), eq("L48-4244d156"), eq(15),
                eq(refTime), any(), eq(42.5), anyDouble(), eq("alice"), anyList()
        )).thenAnswer(inv -> {
            List<PredictedPointDraft> drafts = inv.getArgument(9);
            Prediction p = new Prediction();
            p.setId(10L);
            p.setSensorId(3L);
            p.setModelType(ModelType.GCN_LSTM);
            p.setModelVersion("L48-4244d156");
            p.setHorizonMinutes(15);
            p.setReferenceTime(refTime);
            p.setRequestedAt(inv.getArgument(5));
            p.setLatencyMs(42.5);
            p.setTotalLatencyMs(inv.getArgument(7));
            p.setStatus(PredictionStatus.SUCCESS);
            p.setRequestedBy("alice");
            for (PredictedPointDraft d : drafts) {
                p.addPredictedValue(new PredictedValue(d.stepIndex(), d.targetTime(), d.speed()));
            }
            return p;
        });

        PredictionResponse res = predictionService.createPrediction(
                new PredictionRequest(3L, ModelType.GCN_LSTM, "2012-06-07T13:30:00Z"),
                "alice"
        );

        assertEquals(PredictionStatus.SUCCESS, res.status());
        assertEquals(3, res.values().size());
        // Capteur id=3 -> sensorIds=[1..50] -> colonne d'indice 2 !
        assertEquals(Instant.parse("2012-06-07T13:35:00Z"), res.values().get(0).targetTime());
        assertEquals(102.0, res.values().get(0).speed(), 1e-9);
        assertEquals(Instant.parse("2012-06-07T13:40:00Z"), res.values().get(1).targetTime());
        assertEquals(202.0, res.values().get(1).speed(), 1e-9);
        assertEquals(Instant.parse("2012-06-07T13:45:00Z"), res.values().get(2).targetTime());
        assertEquals(302.0, res.values().get(2).speed(), 1e-9);
    }

    @Test
    void shouldFallbackToSummaryMaxTimestampWhenReferenceTimeIsAbsent() {
        Instant maxTs = Instant.parse("2012-06-13T23:55:00Z");
        when(roadNetworkClient.verifyActiveSensor(1L)).thenReturn(new SensorDto(1L, 9, "Sensor 9", true));
        when(trafficDataClient.getSummary()).thenReturn(new SummaryDto(Instant.parse("2012-05-01T00:00:00Z"), maxTs, 50, 633600, 5));
        when(trafficDataClient.getWindow(48, maxTs)).thenReturn(buildValidWindow(maxTs));
        when(inferenceClient.predict(eq("GCN_LSTM"), any()))
                .thenReturn(new InferencePredictResponse("GCN_LSTM", "L48-test", List.of(5, 10, 15), new double[3][50], 10.0));
        when(archiveService.archiveSuccess(anyLong(), any(), anyString(), anyInt(), eq(maxTs), any(), anyDouble(), anyDouble(), anyString(), anyList()))
                .thenAnswer(inv -> {
                    Prediction p = new Prediction();
                    p.setId(11L);
                    p.setSensorId(1L);
                    p.setModelType(ModelType.GCN_LSTM);
                    p.setModelVersion("L48-test");
                    p.setHorizonMinutes(15);
                    p.setReferenceTime(maxTs);
                    p.setStatus(PredictionStatus.SUCCESS);
                    p.setRequestedBy("anonymous");
                    return p;
                });

        PredictionResponse res = predictionService.createPrediction(
                new PredictionRequest(1L, null, null),
                null
        );

        assertEquals(maxTs, res.referenceTime());
        assertEquals("anonymous", res.requestedBy());
    }

    @Test
    void shouldRejectUnalignedReferenceTimeWith400WithoutArchiving() {
        BadRequestException ex = assertThrows(
                BadRequestException.class,
                () -> predictionService.createPrediction(
                        new PredictionRequest(1L, ModelType.LSTM, "2012-06-07T13:32:00Z"),
                        null
                )
        );
        assertEquals("INVALID_REFERENCE_TIME", ex.getCode());
        verify(archiveService, never()).archiveFailure(anyLong(), any(), anyInt(), any(), any(), any(), anyString(), anyString());
    }

    @Test
    void shouldReturn404WithoutArchivingWhenSensorIsUnknown() {
        when(roadNetworkClient.verifyActiveSensor(9999L))
                .thenThrow(new ResourceNotFoundException("SENSOR_NOT_FOUND", "Capteur inconnu"));

        ResourceNotFoundException ex = assertThrows(
                ResourceNotFoundException.class,
                () -> predictionService.createPrediction(
                        new PredictionRequest(9999L, ModelType.LSTM, "2012-06-07T13:30:00Z"),
                        null
                )
        );
        assertEquals("SENSOR_NOT_FOUND", ex.getCode());
        verify(archiveService, never()).archiveFailure(anyLong(), any(), anyInt(), any(), any(), any(), anyString(), anyString());
    }

    @Test
    void shouldReturn409WithoutArchivingWhenWindowIsIncomplete() {
        Instant refTime = Instant.parse("2012-05-01T00:00:00Z");
        when(roadNetworkClient.verifyActiveSensor(1L)).thenReturn(new SensorDto(1L, 9, "Sensor 9", true));
        when(trafficDataClient.getWindow(48, refTime))
                .thenThrow(new ConflictException("WINDOW_INCOMPLETE", "Fenêtre incomplète"));

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> predictionService.createPrediction(
                        new PredictionRequest(1L, ModelType.LSTM, "2012-05-01T00:00:00Z"),
                        null
                )
        );
        assertEquals("WINDOW_INCOMPLETE", ex.getCode());
        verify(archiveService, never()).archiveFailure(anyLong(), any(), anyInt(), any(), any(), any(), anyString(), anyString());
    }

    @Test
    void shouldArchiveFailedWithAiTimeoutAndThrow503ContainingArchivedId() {
        Instant refTime = Instant.parse("2012-06-07T13:30:00Z");
        when(roadNetworkClient.verifyActiveSensor(1L)).thenReturn(new SensorDto(1L, 9, "Sensor 9", true));
        when(trafficDataClient.getWindow(48, refTime)).thenReturn(buildValidWindow(refTime));
        when(inferenceClient.predict(eq("LSTM"), any()))
                .thenThrow(new InferenceTimeoutException("Read timed out", new RuntimeException()));
        mockArchivedFailure(88L, "AI_TIMEOUT");

        ServiceUnavailableException ex = assertThrows(
                ServiceUnavailableException.class,
                () -> predictionService.createPrediction(
                        new PredictionRequest(1L, ModelType.LSTM, "2012-06-07T13:30:00Z"),
                        "tester"
                )
        );
        assertEquals("AI_TIMEOUT", ex.getCode());
        assertTrue(ex.getMessage().contains("88"));
    }

    @Test
    void shouldArchiveFailedWithCircuitOpenWhenCircuitBreakerPermitsNoCall() {
        Instant refTime = Instant.parse("2012-06-07T13:30:00Z");
        when(roadNetworkClient.verifyActiveSensor(1L)).thenReturn(new SensorDto(1L, 9, "Sensor 9", true));
        when(trafficDataClient.getWindow(48, refTime)).thenReturn(buildValidWindow(refTime));

        CircuitBreaker cb = CircuitBreaker.ofDefaults("inference");
        cb.transitionToOpenState();
        CallNotPermittedException cbEx = CallNotPermittedException.createCallNotPermittedException(cb);

        when(inferenceClient.predict(eq("GCN_LSTM"), any())).thenThrow(cbEx);
        mockArchivedFailure(89L, "CIRCUIT_OPEN");

        ServiceUnavailableException ex = assertThrows(
                ServiceUnavailableException.class,
                () -> predictionService.createPrediction(
                        new PredictionRequest(1L, ModelType.GCN_LSTM, "2012-06-07T13:30:00Z"),
                        null
                )
        );
        assertEquals("CIRCUIT_OPEN", ex.getCode());
        assertTrue(ex.getMessage().contains("89"));
    }

    @Test
    void shouldArchiveFailedWithAiModelNotLoadedWhenModelMissing() {
        Instant refTime = Instant.parse("2012-06-07T13:30:00Z");
        when(roadNetworkClient.verifyActiveSensor(1L)).thenReturn(new SensorDto(1L, 9, "Sensor 9", true));
        when(trafficDataClient.getWindow(48, refTime)).thenReturn(buildValidWindow(refTime));
        when(inferenceClient.predict(eq("GCN_LSTM"), any()))
                .thenThrow(new InferenceModelNotLoadedException("Modèle non chargé", new RuntimeException()));
        mockArchivedFailure(90L, "AI_MODEL_NOT_LOADED");

        ServiceUnavailableException ex = assertThrows(
                ServiceUnavailableException.class,
                () -> predictionService.createPrediction(
                        new PredictionRequest(1L, ModelType.GCN_LSTM, "2012-06-07T13:30:00Z"),
                        null
                )
        );
        assertEquals("AI_MODEL_NOT_LOADED", ex.getCode());
        assertTrue(ex.getMessage().contains("90"));
    }

    private void mockArchivedFailure(long archivedId, String expectedErrorCode) {
        when(archiveService.archiveFailure(
                anyLong(), any(), anyInt(), any(), any(), anyDouble(), eq(expectedErrorCode), anyString()
        )).thenAnswer(inv -> {
            Prediction failed = new Prediction();
            failed.setId(archivedId);
            failed.setStatus(PredictionStatus.FAILED);
            failed.setErrorCode(expectedErrorCode);
            return failed;
        });
    }

    private static WindowDto buildValidWindow(Instant end) {
        List<Long> sensorIds = LongStream.rangeClosed(1, 50).boxed().toList();
        List<Instant> timestamps = new ArrayList<>(48);
        for (int i = 0; i < 48; i++) {
            timestamps.add(end.minusSeconds((47L - i) * 300L));
        }
        double[][] values = new double[48][50];
        for (int r = 0; r < 48; r++) {
            for (int c = 0; c < 50; c++) {
                values[r][c] = 60.0;
            }
        }
        return new WindowDto(48, timestamps, sensorIds, values);
    }
}
