package com.urbanflow.trafficforecast.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.urbanflow.trafficforecast.client.TrafficDataClient;
import com.urbanflow.trafficforecast.client.TrafficDataClient.ObservationItemDto;
import com.urbanflow.trafficforecast.dto.ComparisonResponse;
import com.urbanflow.trafficforecast.entity.Comparison;
import com.urbanflow.trafficforecast.entity.ModelType;
import com.urbanflow.trafficforecast.entity.PredictedValue;
import com.urbanflow.trafficforecast.entity.Prediction;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.exception.ResourceNotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ComparisonServiceTest {

    @Mock
    private PredictionArchiveService archiveService;

    @Mock
    private TrafficDataClient trafficDataClient;

    private ComparisonService comparisonService;

    @BeforeEach
    void setUp() {
        comparisonService = new ComparisonService(archiveService, trafficDataClient);
    }

    @Test
    void shouldComputeExactComparisonOnceAndReuseExistingOnRepeatedCall() {
        Instant t1 = Instant.parse("2012-06-07T13:35:00Z");
        Instant t2 = Instant.parse("2012-06-07T13:40:00Z");
        Instant t3 = Instant.parse("2012-06-07T13:45:00Z");

        Prediction pred = new Prediction();
        pred.setId(5L);
        pred.setSensorId(1L);
        pred.setModelType(ModelType.GCN_LSTM);
        pred.setStatus(PredictionStatus.SUCCESS);
        pred.addPredictedValue(new PredictedValue(1, t1, 61.0));
        pred.addPredictedValue(new PredictedValue(2, t2, 58.0));
        pred.addPredictedValue(new PredictedValue(3, t3, 62.0));

        when(archiveService.findWithValuesById(5L)).thenReturn(Optional.of(pred));
        when(trafficDataClient.getObservations(1L, t1, t3, 10)).thenReturn(List.of(
                new ObservationItemDto(1L, t1, 60.0), // err = +1
                new ObservationItemDto(1L, t2, 60.0), // err = -2
                new ObservationItemDto(1L, t3, 60.0)  // err = +2
        ));

        Instant fixedComputedAt = Instant.parse("2026-12-26T15:00:00Z");
        Comparison saved = new Comparison(5L, 5.0 / 3.0, Math.sqrt(3.0), 3, fixedComputedAt);

        when(archiveService.findComparisonByPredictionId(5L))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(saved));
        when(archiveService.saveComparisonOnce(eq(5L), anyDouble(), anyDouble(), eq(3)))
                .thenReturn(saved);

        ComparisonResponse first = comparisonService.comparePrediction(5L);
        ComparisonResponse second = comparisonService.comparePrediction(5L);

        assertEquals(5.0 / 3.0, first.mae(), 1e-12);
        assertEquals(Math.sqrt(3.0), first.rmse(), 1e-12);
        assertEquals(3, first.nbPoints());
        assertEquals(fixedComputedAt, first.computedAt());
        assertEquals(fixedComputedAt, second.computedAt());

        // Enregistré une seule fois, pas de doublon au second appel
        verify(archiveService, times(1)).saveComparisonOnce(eq(5L), anyDouble(), anyDouble(), anyInt());
    }

    @Test
    void shouldReturn409WhenPredictionStatusIsFailed() {
        Prediction failed = new Prediction();
        failed.setId(6L);
        failed.setStatus(PredictionStatus.FAILED);
        when(archiveService.findWithValuesById(6L)).thenReturn(Optional.of(failed));

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> comparisonService.comparePrediction(6L)
        );
        assertEquals("PREDICTION_FAILED", ex.getCode());
        verify(archiveService, never()).saveComparisonOnce(any(), anyDouble(), anyDouble(), anyInt());
    }

    @Test
    void shouldReturn409WhenObservationsAreMissing() {
        Instant t1 = Instant.parse("2012-06-14T00:00:00Z");
        Instant t2 = Instant.parse("2012-06-14T00:05:00Z");
        Instant t3 = Instant.parse("2012-06-14T00:10:00Z");

        Prediction pred = new Prediction();
        pred.setId(7L);
        pred.setSensorId(1L);
        pred.setStatus(PredictionStatus.SUCCESS);
        pred.addPredictedValue(new PredictedValue(1, t1, 60.0));
        pred.addPredictedValue(new PredictedValue(2, t2, 60.0));
        pred.addPredictedValue(new PredictedValue(3, t3, 60.0));

        when(archiveService.findWithValuesById(7L)).thenReturn(Optional.of(pred));
        // Seulement 2 points observés sur 3
        when(trafficDataClient.getObservations(1L, t1, t3, 10)).thenReturn(List.of(
                new ObservationItemDto(1L, t1, 59.0),
                new ObservationItemDto(1L, t2, 58.5)
        ));

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> comparisonService.comparePrediction(7L)
        );
        assertEquals("OBSERVATIONS_MISSING", ex.getCode());
    }

    @Test
    void shouldReturn404WhenPredictionIsUnknown() {
        when(archiveService.findWithValuesById(999L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(
                ResourceNotFoundException.class,
                () -> comparisonService.comparePrediction(999L)
        );
        assertEquals("PREDICTION_NOT_FOUND", ex.getCode());
    }
}
