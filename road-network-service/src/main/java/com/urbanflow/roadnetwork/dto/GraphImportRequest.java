package com.urbanflow.roadnetwork.dto;

import jakarta.validation.constraints.NotNull;

public record GraphImportRequest(
        @NotNull(message = "externalIds est obligatoire")
        int[] externalIds,

        @NotNull(message = "distances est obligatoire")
        double[][] distances,

        Double epsilon,
        Double sigma
) {
}
