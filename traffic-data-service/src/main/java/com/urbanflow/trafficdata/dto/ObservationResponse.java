package com.urbanflow.trafficdata.dto;

import java.time.Instant;

public record ObservationResponse(
        Long sensorId,
        Instant timestamp,
        double speed
) {
}
