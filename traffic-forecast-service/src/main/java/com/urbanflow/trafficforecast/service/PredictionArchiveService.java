package com.urbanflow.trafficforecast.service;

import com.urbanflow.trafficforecast.entity.Comparison;
import com.urbanflow.trafficforecast.entity.ModelType;
import com.urbanflow.trafficforecast.entity.PredictedValue;
import com.urbanflow.trafficforecast.entity.Prediction;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import com.urbanflow.trafficforecast.repository.ComparisonRepository;
import com.urbanflow.trafficforecast.repository.PredictionRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PredictionArchiveService {

    public record PredictedPointDraft(int stepIndex, Instant targetTime, double speed) {
    }

    private final PredictionRepository predictionRepository;
    private final ComparisonRepository comparisonRepository;

    public PredictionArchiveService(
            PredictionRepository predictionRepository,
            ComparisonRepository comparisonRepository) {
        this.predictionRepository = predictionRepository;
        this.comparisonRepository = comparisonRepository;
    }

    @Transactional
    public Prediction archiveSuccess(
            long sensorId,
            ModelType modelType,
            String modelVersion,
            int horizonMinutes,
            Instant referenceTime,
            Instant requestedAt,
            double latencyMs,
            double totalLatencyMs,
            String requestedBy,
            List<PredictedPointDraft> points) {
        Prediction prediction = new Prediction();
        prediction.setSensorId(sensorId);
        prediction.setModelType(modelType);
        prediction.setModelVersion(modelVersion);
        prediction.setHorizonMinutes(horizonMinutes);
        prediction.setReferenceTime(referenceTime);
        prediction.setRequestedAt(requestedAt);
        prediction.setLatencyMs(latencyMs);
        prediction.setTotalLatencyMs(totalLatencyMs);
        prediction.setStatus(PredictionStatus.SUCCESS);
        prediction.setErrorCode(null);
        prediction.setRequestedBy(requestedBy);

        for (PredictedPointDraft pt : points) {
            prediction.addPredictedValue(new PredictedValue(pt.stepIndex(), pt.targetTime(), pt.speed()));
        }

        return predictionRepository.saveAndFlush(prediction);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Prediction archiveFailure(
            long sensorId,
            ModelType modelType,
            int horizonMinutes,
            Instant referenceTime,
            Instant requestedAt,
            Double totalLatencyMs,
            String errorCode,
            String requestedBy) {
        Prediction prediction = new Prediction();
        prediction.setSensorId(sensorId);
        prediction.setModelType(modelType);
        prediction.setModelVersion(null);
        prediction.setHorizonMinutes(horizonMinutes);
        prediction.setReferenceTime(referenceTime);
        prediction.setRequestedAt(requestedAt);
        prediction.setLatencyMs(null);
        prediction.setTotalLatencyMs(totalLatencyMs);
        prediction.setStatus(PredictionStatus.FAILED);
        prediction.setErrorCode(errorCode);
        prediction.setRequestedBy(requestedBy);

        return predictionRepository.saveAndFlush(prediction);
    }

    @Transactional(readOnly = true)
    public Optional<Prediction> findWithValuesById(Long id) {
        return predictionRepository.findWithValuesById(id);
    }

    @Transactional(readOnly = true)
    public Page<Prediction> findAllBySpecification(Specification<Prediction> spec, Pageable pageable) {
        return predictionRepository.findAll(spec, pageable);
    }

    @Transactional(readOnly = true)
    public Optional<Comparison> findComparisonByPredictionId(Long predictionId) {
        return comparisonRepository.findByPredictionId(predictionId);
    }

    public Comparison saveComparisonOnce(Long predictionId, double mae, double rmse, int nbPoints) {
        try {
            return insertComparisonInNewTx(predictionId, mae, rmse, nbPoints);
        } catch (DataIntegrityViolationException ex) {
            return findComparisonByPredictionId(predictionId)
                    .orElseThrow(() -> ex);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Comparison insertComparisonInNewTx(Long predictionId, double mae, double rmse, int nbPoints) {
        Optional<Comparison> existing = comparisonRepository.findByPredictionId(predictionId);
        if (existing.isPresent()) {
            return existing.get();
        }
        Comparison created = new Comparison(
                predictionId,
                mae,
                rmse,
                nbPoints,
                Instant.now().truncatedTo(ChronoUnit.MICROS)
        );
        return comparisonRepository.saveAndFlush(created);
    }
}
