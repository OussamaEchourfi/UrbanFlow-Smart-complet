package com.urbanflow.trafficdata.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.urbanflow.trafficdata.config.DataProperties;
import com.urbanflow.trafficdata.dto.WindowResponse;
import com.urbanflow.trafficdata.entity.Observation;
import com.urbanflow.trafficdata.exception.ConflictException;
import com.urbanflow.trafficdata.exception.ResourceNotFoundException;
import com.urbanflow.trafficdata.repository.ObservationRepository;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WindowServiceTest {

    @Mock
    private ObservationRepository observationRepository;

    private WindowService windowService;

    @BeforeEach
    void setUp() {
        windowService = new WindowService(observationRepository, new DataProperties());
    }

    @Test
    void shouldAssembleCompleteWindowWithAscendingSensorsAndTimestamps() {
        Instant t0 = Instant.parse("2012-05-01T00:00:00Z");
        Instant t1 = Instant.parse("2012-05-01T00:05:00Z");
        Instant t2 = Instant.parse("2012-05-01T00:10:00Z");

        // Observations volontairement fournies dans un ordre non trié sur sensorId (10 puis 2)
        List<Observation> rows = List.of(
                new Observation(1L, 10L, t0, 70.0),
                new Observation(1L, 10L, t1, 71.0),
                new Observation(1L, 10L, t2, 72.0),
                new Observation(1L, 2L, t0, 50.0),
                new Observation(1L, 2L, t1, 51.0),
                new Observation(1L, 2L, t2, 52.0)
        );
        when(observationRepository.findAllInPeriod(t0, t2)).thenReturn(rows);

        WindowResponse win = windowService.getWindow(3, "2012-05-01T00:10:00Z");

        assertEquals(3, win.size());
        assertEquals(List.of(2L, 10L), win.sensorIds());
        assertEquals(List.of(t0, t1, t2), win.timestamps());
        assertEquals(50.0, win.values()[0][0], 1e-9);
        assertEquals(70.0, win.values()[0][1], 1e-9);
        assertEquals(52.0, win.values()[2][0], 1e-9);
        assertEquals(72.0, win.values()[2][1], 1e-9);
    }

    @Test
    void shouldThrowWindowIncompleteWhenObservationIsMissing() {
        Instant t0 = Instant.parse("2012-05-01T00:00:00Z");
        Instant t2 = Instant.parse("2012-05-01T00:10:00Z");

        // Capteur 2 n'a que 2 points sur 3 (t1 manquant)
        List<Observation> rows = List.of(
                new Observation(1L, 2L, t0, 50.0),
                new Observation(1L, 2L, t2, 52.0)
        );
        when(observationRepository.findAllInPeriod(t0, t2)).thenReturn(rows);

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> windowService.getWindow(3, "2012-05-01T00:10:00Z")
        );
        assertEquals("WINDOW_INCOMPLETE", ex.getCode());
    }

    @Test
    void shouldThrowNoObservationsWhenDatabaseIsEmpty() {
        when(observationRepository.findMaxTimestamp()).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(
                ResourceNotFoundException.class,
                () -> windowService.getWindow(48, null)
        );
        assertEquals("NO_OBSERVATIONS", ex.getCode());
    }

    @Test
    void shouldThrowNoObservationsWhenEndIsProvidedAndDatabaseIsEmpty() {
        when(observationRepository.findAllInPeriod(any(), any())).thenReturn(Collections.emptyList());
        when(observationRepository.findMaxTimestamp()).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(
                ResourceNotFoundException.class,
                () -> windowService.getWindow(48, "2012-05-01T03:55:00Z")
        );
        assertEquals("NO_OBSERVATIONS", ex.getCode());
    }
}
