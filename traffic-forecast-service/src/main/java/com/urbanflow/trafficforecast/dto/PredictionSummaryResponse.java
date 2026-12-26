package com.urbanflow.trafficforecast.dto;

import com.urbanflow.trafficforecast.entity.ModelType;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import java.time.Instant;

public record PredictionSummaryResponse(
        Long id,
        Long sensorId,
        ModelType modelType,
        String modelVersion,
        Instant referenceTime,
        Instant requestedAt,
        Double latencyMs,
        Double totalLatencyMs,
        PredictionStatus status,
        String errorCode
) {
}
