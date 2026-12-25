package com.urbanflow.roadnetwork.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record EdgeRequest(
        @NotNull(message = "sourceId est obligatoire")
        Long sourceId,

        @NotNull(message = "targetId est obligatoire")
        Long targetId,

        @NotNull(message = "distance est obligatoire")
        @Positive(message = "distance doit être strictement positive")
        Double distance
) {
}
