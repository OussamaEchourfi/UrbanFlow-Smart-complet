package com.urbanflow.trafficforecast.service;

import com.urbanflow.trafficforecast.client.TrafficDataClient;
import com.urbanflow.trafficforecast.client.TrafficDataClient.ObservationItemDto;
import com.urbanflow.trafficforecast.dto.ComparisonPointResponse;
import com.urbanflow.trafficforecast.dto.ComparisonResponse;
import com.urbanflow.trafficforecast.entity.Comparison;
import com.urbanflow.trafficforecast.entity.PredictedValue;
import com.urbanflow.trafficforecast.entity.Prediction;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.exception.ResourceNotFoundException;
import com.urbanflow.trafficforecast.service.MetricsCalculator.ErrorMetrics;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Service de comparaison observé / prédit SANS transaction englobante pendant l'appel HTTP
 * à traffic-data-service.
 */
@Service
public class ComparisonService {

    private final PredictionArchiveService archiveService;
    private final TrafficDataClient trafficDataClient;
    private final MetricsCalculator metricsCalculator = new MetricsCalculator();

    public ComparisonService(
            PredictionArchiveService archiveService,
            TrafficDataClient trafficDataClient) {
        this.archiveService = archiveService;
        this.trafficDataClient = trafficDataClient;
    }

    public ComparisonResponse comparePrediction(Long predictionId) {
        Prediction prediction = archiveService.findWithValuesById(predictionId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "PREDICTION_NOT_FOUND",
                        "Prévision introuvable : id=" + predictionId
                ));

        if (prediction.getStatus() == PredictionStatus.FAILED) {
            throw new ConflictException(
                    "PREDICTION_FAILED",
                    "La prévision id=" + predictionId + " est en statut FAILED et ne peut pas être comparée."
            );
        }

        List<PredictedValue> sortedValues = prediction.getValues().stream()
                .sorted(Comparator.comparingInt(PredictedValue::getStepIndex))
                .toList();
        if (sortedValues.isEmpty()) {
            throw new ConflictException(
                    "PREDICTION_FAILED",
                    "La prévision id=" + predictionId + " ne contient aucune valeur prédite."
            );
        }

        Instant target1 = sortedValues.get(0).getTargetTime();
        Instant targetLast = sortedValues.get(sortedValues.size() - 1).getTargetTime();

        List<ObservationItemDto> observations = trafficDataClient.getObservations(
                prediction.getSensorId(),
                target1,
                targetLast,
                10
        );

        Map<Instant, Double> observedByTimestamp = new HashMap<>();
        for (ObservationItemDto obs : observations) {
            observedByTimestamp.put(obs.timestamp(), obs.speed());
        }

        int expectedPoints = sortedValues.size();
        double[] observedArr = new double[expectedPoints];
        double[] predictedArr = new double[expectedPoints];
        List<ComparisonPointResponse> points = new ArrayList<>(expectedPoints);

        for (int i = 0; i < expectedPoints; i++) {
            PredictedValue pv = sortedValues.get(i);
            Double obsSpeed = observedByTimestamp.get(pv.getTargetTime());
            if (obsSpeed == null) {
                throw new ConflictException(
                        "OBSERVATIONS_MISSING",
                        "Observation réelle manquante pour sensorId=" + prediction.getSensorId()
                                + " à targetTime=" + pv.getTargetTime()
                );
            }
            observedArr[i] = obsSpeed;
            predictedArr[i] = pv.getSpeed();
            points.add(new ComparisonPointResponse(pv.getTargetTime(), obsSpeed, pv.getSpeed()));
        }

        Optional<Comparison> existingOpt = archiveService.findComparisonByPredictionId(predictionId);
        Comparison comparison;
        if (existingOpt.isPresent()) {
            comparison = existingOpt.get();
        } else {
            ErrorMetrics metrics = metricsCalculator.compute(observedArr, predictedArr);
            comparison = archiveService.saveComparisonOnce(
                    predictionId,
                    metrics.mae(),
                    metrics.rmse(),
                    metrics.nbPoints()
            );
        }

        return new ComparisonResponse(
                predictionId,
                comparison.getMae(),
                comparison.getRmse(),
                comparison.getNbPoints(),
                comparison.getComputedAt(),
                points
        );
    }
}
