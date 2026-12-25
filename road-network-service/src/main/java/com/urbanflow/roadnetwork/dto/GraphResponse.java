package com.urbanflow.roadnetwork.dto;

import java.util.List;

public record GraphResponse(
        List<SensorResponse> sensors,
        List<EdgeResponse> edges
) {
}
