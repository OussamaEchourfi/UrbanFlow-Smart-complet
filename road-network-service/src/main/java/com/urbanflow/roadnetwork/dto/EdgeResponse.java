package com.urbanflow.roadnetwork.dto;

public record EdgeResponse(
        Long id,
        Long sourceId,
        Long targetId,
        double distance,
        double weight
) {
}
