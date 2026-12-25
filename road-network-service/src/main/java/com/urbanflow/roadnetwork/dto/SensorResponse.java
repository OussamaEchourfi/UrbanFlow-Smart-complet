package com.urbanflow.roadnetwork.dto;

public record SensorResponse(
        Long id,
        Integer externalId,
        String name,
        Double displayX,
        Double displayY,
        boolean active
) {
}
