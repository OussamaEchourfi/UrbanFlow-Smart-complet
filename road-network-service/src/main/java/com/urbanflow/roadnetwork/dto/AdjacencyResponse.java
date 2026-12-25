package com.urbanflow.roadnetwork.dto;

import java.util.List;

public record AdjacencyResponse(
        List<Long> sensorIds,
        List<Integer> externalIds,
        double[][] values,
        String normalization
) {
}
