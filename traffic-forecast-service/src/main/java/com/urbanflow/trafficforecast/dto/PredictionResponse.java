package com.urbanflow.trafficforecast.dto;

import com.urbanflow.trafficforecast.entity.ModelType;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import java.time.Instant;
import java.util.List;

public record PredictionResponse(
        Long id,
        Long sensorId,
        ModelType modelType,
        String modelVersion,
        int horizonMinutes,
        Instant referenceTime,
        Instant requestedAt,
        Double latencyMs,
        Double totalLatencyMs,
        PredictionStatus status,
        String errorCode,
        String requestedBy,
        List<PredictedValueResponse> values
) {
}
