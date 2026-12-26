package com.urbanflow.trafficdata.dto;

import java.time.Instant;
import java.util.List;

public record WindowResponse(
        int size,
        List<Instant> timestamps,
        List<Long> sensorIds,
        double[][] values
) {
}
