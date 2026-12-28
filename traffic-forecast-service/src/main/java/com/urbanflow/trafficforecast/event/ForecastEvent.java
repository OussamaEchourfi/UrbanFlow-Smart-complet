package com.urbanflow.trafficforecast.event;

import java.time.Instant;

public record ForecastEvent(
        Long predictionId,
        long sensorId,
        String modelType,
        String modelVersion,
        String status,
        String errorCode,
        Double latencyMs,
        Instant occurredAt
) {
}
