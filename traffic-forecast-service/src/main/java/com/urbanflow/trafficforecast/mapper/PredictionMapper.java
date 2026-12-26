package com.urbanflow.trafficforecast.mapper;

import com.urbanflow.trafficforecast.config.ForecastProperties;
import com.urbanflow.trafficforecast.dto.PredictedValueResponse;
import com.urbanflow.trafficforecast.dto.PredictionResponse;
import com.urbanflow.trafficforecast.dto.PredictionSummaryResponse;
import com.urbanflow.trafficforecast.entity.PredictedValue;
import com.urbanflow.trafficforecast.entity.Prediction;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class PredictionMapper {

    private final ForecastProperties forecastProperties;

    public PredictionMapper(ForecastProperties forecastProperties) {
        this.forecastProperties = forecastProperties;
    }

    public PredictionResponse toResponse(Prediction entity) {
        int stepMinutes = forecastProperties.getStepMinutes();
        List<PredictedValueResponse> valueDtos = entity.getValues() == null
                ? List.of()
                : entity.getValues().stream()
                        .sorted(Comparator.comparingInt(PredictedValue::getStepIndex))
                        .map(pv -> new PredictedValueResponse(
                                pv.getStepIndex(),
                                pv.getStepIndex() * stepMinutes,
                                pv.getTargetTime(),
                                pv.getSpeed()
                        ))
                        .toList();

        return new PredictionResponse(
                entity.getId(),
                entity.getSensorId(),
                entity.getModelType(),
                entity.getModelVersion(),
                entity.getHorizonMinutes(),
                entity.getReferenceTime(),
                entity.getRequestedAt(),
                entity.getLatencyMs(),
                entity.getTotalLatencyMs(),
                entity.getStatus(),
                entity.getErrorCode(),
                entity.getRequestedBy(),
                valueDtos
        );
    }

    public PredictionSummaryResponse toSummary(Prediction entity) {
        return new PredictionSummaryResponse(
                entity.getId(),
                entity.getSensorId(),
                entity.getModelType(),
                entity.getModelVersion(),
                entity.getReferenceTime(),
                entity.getRequestedAt(),
                entity.getLatencyMs(),
                entity.getTotalLatencyMs(),
                entity.getStatus(),
                entity.getErrorCode()
        );
    }
}
