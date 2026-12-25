package com.urbanflow.roadnetwork.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SensorRequest(
        @NotNull(message = "externalId est obligatoire")
        Integer externalId,

        @Size(max = 100, message = "name ne doit pas dépasser 100 caractères")
        String name,

        Double displayX,
        Double displayY
) {
}
