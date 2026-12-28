package com.urbanflow.trafficforecast.event;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.service.ComparisonService;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UrbanFlowEventListenerTest {

    @Test
    void onForecastEvent_triggersComparisonWhenSuccess() {
        ComparisonService comparisonService = mock(ComparisonService.class);
        UrbanFlowEventListener listener = new UrbanFlowEventListener(comparisonService);

        ForecastEvent event = new ForecastEvent(
                42L, 1L, "GCN_LSTM", "L48-4244d156", "SUCCESS", null, 180.0, Instant.now()
        );
        listener.onForecastEvent(event);

        verify(comparisonService).comparePrediction(42L);
    }

    @Test
    void onForecastEvent_ignoresFailedStatus() {
        ComparisonService comparisonService = mock(ComparisonService.class);
        UrbanFlowEventListener listener = new UrbanFlowEventListener(comparisonService);

        ForecastEvent event = new ForecastEvent(
                43L, 1L, "GCN_LSTM", null, "FAILED", "AI_UNAVAILABLE", null, Instant.now()
        );
        listener.onForecastEvent(event);

        verifyNoInteractions(comparisonService);
    }

    @Test
    void onForecastEvent_swallowsMissingObservationsConflict() {
        ComparisonService comparisonService = mock(ComparisonService.class);
        when(comparisonService.comparePrediction(44L))
                .thenThrow(new ConflictException("OBSERVATIONS_MISSING", "missing"));
        UrbanFlowEventListener listener = new UrbanFlowEventListener(comparisonService);

        ForecastEvent event = new ForecastEvent(
                44L, 1L, "LSTM", "L48-e82f56ba", "SUCCESS", null, 120.0, Instant.now()
        );
        listener.onForecastEvent(event);

        verify(comparisonService).comparePrediction(44L);
    }
}
