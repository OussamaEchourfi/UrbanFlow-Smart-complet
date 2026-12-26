package com.urbanflow.trafficforecast.dto;

import java.time.Instant;

public record ComparisonPointResponse(
        Instant targetTime,
        double observed,
        double predicted
) {
}
