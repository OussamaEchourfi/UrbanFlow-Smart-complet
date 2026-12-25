package com.urbanflow.roadnetwork.dto;

public record NeighborResponse(
        Long sensorId,
        double distance,
        double weight
) {
}
