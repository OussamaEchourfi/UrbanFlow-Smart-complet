package com.urbanflow.trafficforecast.dto;

import com.urbanflow.trafficforecast.entity.ModelType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PredictionRequest(
        @NotNull(message = "sensorId est obligatoire")
        @Positive(message = "sensorId doit être strictement positif")
        Long sensorId,

        ModelType modelType,

        String referenceTime
) {
}
