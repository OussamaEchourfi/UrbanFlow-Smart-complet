package com.urbanflow.trafficdata.dto;

import java.time.Instant;

public record ObservationSummaryResponse(
        Instant minTimestamp,
        Instant maxTimestamp,
        long sensorCount,
        long observationCount,
        int stepMinutes
) {
}
