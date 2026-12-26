package com.urbanflow.trafficforecast.dto;

import java.time.Instant;
import java.util.List;

public record ComparisonResponse(
        Long predictionId,
        double mae,
        double rmse,
        int nbPoints,
        Instant computedAt,
        List<ComparisonPointResponse> points
) {
}
