package com.urbanflow.trafficforecast.dto;

import java.time.Instant;

public record PredictedValueResponse(
        int stepIndex,
        int minutesAhead,
        Instant targetTime,
        double speed
) {
}
