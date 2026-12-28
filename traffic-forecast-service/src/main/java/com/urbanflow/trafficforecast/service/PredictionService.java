package com.urbanflow.trafficforecast.service;

import com.urbanflow.trafficforecast.client.InferenceClient;
import com.urbanflow.trafficforecast.client.InferenceClient.InferencePredictResponse;
import com.urbanflow.trafficforecast.client.RoadNetworkClient;
import com.urbanflow.trafficforecast.client.TrafficDataClient;
import com.urbanflow.trafficforecast.client.TrafficDataClient.SummaryDto;
import com.urbanflow.trafficforecast.client.TrafficDataClient.WindowDto;
import com.urbanflow.trafficforecast.config.ForecastProperties;
import com.urbanflow.trafficforecast.event.ForecastEventPublisher;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.urbanflow.trafficforecast.dto.PageResponse;
import com.urbanflow.trafficforecast.dto.PredictionRequest;
import com.urbanflow.trafficforecast.dto.PredictionResponse;
import com.urbanflow.trafficforecast.dto.PredictionSummaryResponse;
import com.urbanflow.trafficforecast.entity.ModelType;
import com.urbanflow.trafficforecast.entity.Prediction;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import com.urbanflow.trafficforecast.exception.BadGatewayException;
import com.urbanflow.trafficforecast.exception.BadRequestException;
import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.exception.InferenceBadRequestException;
import com.urbanflow.trafficforecast.exception.InferenceModelNotLoadedException;
import com.urbanflow.trafficforecast.exception.InferenceTimeoutException;
import com.urbanflow.trafficforecast.exception.InferenceUnavailableException;
import com.urbanflow.trafficforecast.exception.ResourceNotFoundException;
import com.urbanflow.trafficforecast.exception.ServiceUnavailableException;
import com.urbanflow.trafficforecast.mapper.PredictionMapper;
import com.urbanflow.trafficforecast.service.PredictionArchiveService.PredictedPointDraft;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import jakarta.persistence.criteria.Predicate;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

/**
 * Service d'orchestration SANS transaction englobante : aucune transaction base de données
 * n'est ouverte pendant les appels HTTP vers road-network, traffic-data et ai-inference.
 */
@Service
public class PredictionService {

    private static final int MAX_PAGE_SIZE = 200;

    private final RoadNetworkClient roadNetworkClient;
    private final TrafficDataClient trafficDataClient;
    private final InferenceClient inferenceClient;
    private final PredictionArchiveService archiveService;
    private final PredictionMapper predictionMapper;
    private final ForecastProperties forecastProperties;
    private final ForecastEventPublisher eventPublisher;

    public PredictionService(
            RoadNetworkClient roadNetworkClient,
            TrafficDataClient trafficDataClient,
            InferenceClient inferenceClient,
            PredictionArchiveService archiveService,
            PredictionMapper predictionMapper,
            ForecastProperties forecastProperties) {
        this(roadNetworkClient, trafficDataClient, inferenceClient, archiveService,
                predictionMapper, forecastProperties, null);
    }

    @Autowired
    public PredictionService(
            RoadNetworkClient roadNetworkClient,
            TrafficDataClient trafficDataClient,
            InferenceClient inferenceClient,
            PredictionArchiveService archiveService,
            PredictionMapper predictionMapper,
            ForecastProperties forecastProperties,
            ObjectProvider<ForecastEventPublisher> eventPublisherProvider) {
        this.roadNetworkClient = roadNetworkClient;
        this.trafficDataClient = trafficDataClient;
        this.inferenceClient = inferenceClient;
        this.archiveService = archiveService;
        this.predictionMapper = predictionMapper;
        this.forecastProperties = forecastProperties;
        this.eventPublisher = eventPublisherProvider != null ? eventPublisherProvider.getIfAvailable() : null;
    }

    public PredictionResponse createPrediction(PredictionRequest request, String authUserHeader) {
        Instant requestedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        long t0Nanos = System.nanoTime();

        ModelType modelType = request.modelType() != null
                ? request.modelType()
                : forecastProperties.getDefaultModel();
        String requestedBy = normalizeRequestedBy(authUserHeader);
        int stepMinutes = forecastProperties.getStepMinutes();
        int horizonSteps = forecastProperties.getHorizonSteps();
        int horizonMinutes = stepMinutes * horizonSteps;
        int windowSize = forecastProperties.getWindowSize();
        int expectedSensors = forecastProperties.getExpectedSensors();

        Instant parsedReferenceTime = null;
        if (request.referenceTime() != null && !request.referenceTime().isBlank()) {
            parsedReferenceTime = parseAndValidateReferenceTime(request.referenceTime(), stepMinutes);
        }

        // 1. Vérification du capteur auprès de road-network-service (aucun archivage si erreur)
        long sensorId = request.sensorId();
        roadNetworkClient.verifyActiveSensor(sensorId);

        // 2. Détermination de referenceTime si absent
        Instant referenceTime = parsedReferenceTime;
        if (referenceTime == null) {
            SummaryDto summary = trafficDataClient.getSummary();
            if (summary == null || summary.maxTimestamp() == null) {
                throw new ResourceNotFoundException(
                        "NO_OBSERVATIONS",
                        "Aucune observation disponible dans traffic-data-service."
                );
            }
            referenceTime = summary.maxTimestamp();
        }

        // 3. Lecture et validation de la fenêtre (48 x 50)
        WindowDto window = trafficDataClient.getWindow(windowSize, referenceTime);
        if (window == null
                || window.sensorIds() == null
                || window.sensorIds().size() != expectedSensors
                || window.values() == null
                || window.values().length != windowSize) {
            throw new ConflictException(
                    "WINDOW_INCOMPLETE",
                    "La fenêtre retournée n'a pas la dimension attendue (" + windowSize + "x" + expectedSensors + ")."
            );
        }
        for (int r = 0; r < windowSize; r++) {
            if (window.values()[r] == null || window.values()[r].length != expectedSensors) {
                throw new ConflictException(
                        "WINDOW_INCOMPLETE",
                        "Ligne " + r + " de la fenêtre invalide (attendu " + expectedSensors + " capteurs)."
                );
            }
        }

        int sensorColumn = window.sensorIds().indexOf(sensorId);
        if (sensorColumn < 0) {
            throw new ResourceNotFoundException(
                    "SENSOR_NOT_FOUND",
                    "Le capteur id=" + sensorId + " est absent des observations de la fenêtre."
            );
        }

        // 4, 5 & 6. Appel ai-inference + archivage court (SUCCESS ou FAILED)
        try {
            InferencePredictResponse aiResponse = inferenceClient.predict(modelType.name(), window.values());
            double[][] preds = aiResponse.predictions();
            if (preds.length != horizonSteps) {
                throw new InferenceUnavailableException(
                        "Nombre d'horizons invalide reçu d'ai-inference : " + preds.length
                );
            }

            List<PredictedPointDraft> points = new ArrayList<>(horizonSteps);
            for (int k = 1; k <= horizonSteps; k++) {
                double[] stepRow = preds[k - 1];
                if (stepRow == null || stepRow.length != expectedSensors) {
                    throw new InferenceUnavailableException(
                            "Dimension de prédiction invalide à l'horizon k=" + k
                    );
                }
                Instant targetTime = referenceTime.plus(Duration.ofMinutes((long) stepMinutes * k));
                double speed = stepRow[sensorColumn];
                points.add(new PredictedPointDraft(k, targetTime, speed));
            }

            double totalLatencyMs = elapsedMillis(t0Nanos);
            Prediction saved = archiveService.archiveSuccess(
                    sensorId,
                    modelType,
                    aiResponse.modelVersion(),
                    horizonMinutes,
                    referenceTime,
                    requestedAt,
                    aiResponse.latencyMs(),
                    totalLatencyMs,
                    requestedBy,
                    points
            );
            if (eventPublisher != null) {
                eventPublisher.publishForecastOutcome(saved);
            }
            return predictionMapper.toResponse(saved);
        } catch (InferenceTimeoutException ex) {
            throw archiveAndBuild503(
                    sensorId, modelType, horizonMinutes, referenceTime, requestedAt,
                    t0Nanos, "AI_TIMEOUT", requestedBy, ex
            );
        } catch (CallNotPermittedException ex) {
            throw archiveAndBuild503(
                    sensorId, modelType, horizonMinutes, referenceTime, requestedAt,
                    t0Nanos, "CIRCUIT_OPEN", requestedBy, ex
            );
        } catch (InferenceModelNotLoadedException ex) {
            throw archiveAndBuild503(
                    sensorId, modelType, horizonMinutes, referenceTime, requestedAt,
                    t0Nanos, "AI_MODEL_NOT_LOADED", requestedBy, ex
            );
        } catch (InferenceBadRequestException ex) {
            double totalLatencyMs = elapsedMillis(t0Nanos);
            Prediction failed = archiveService.archiveFailure(
                    sensorId, modelType, horizonMinutes, referenceTime, requestedAt,
                    totalLatencyMs, "AI_BAD_REQUEST", requestedBy
            );
            throw new BadGatewayException(
                    "AI_BAD_REQUEST",
                    "Contrat d'inférence rejeté par ai-inference (prévision archivée id=" + failed.getId() + ").",
                    ex
            );
        } catch (InferenceUnavailableException ex) {
            throw archiveAndBuild503(
                    sensorId, modelType, horizonMinutes, referenceTime, requestedAt,
                    t0Nanos, "AI_UNAVAILABLE", requestedBy, ex
            );
        }
    }

    public PredictionResponse getPrediction(Long id) {
        Prediction prediction = archiveService.findWithValuesById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "PREDICTION_NOT_FOUND",
                        "Prévision introuvable : id=" + id
                ));
        return predictionMapper.toResponse(prediction);
    }

    public PageResponse<PredictionSummaryResponse> listPredictions(
            Long sensorId,
            PredictionStatus status,
            ModelType modelType,
            String rawFrom,
            String rawTo,
            int page,
            int size) {
        if (page < 0) {
            throw new BadRequestException("VALIDATION_ERROR", "Le paramètre page doit être >= 0.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException(
                    "VALIDATION_ERROR",
                    "Le paramètre size doit être compris entre 1 et " + MAX_PAGE_SIZE + "."
            );
        }

        Instant from = parseOptionalInstant(rawFrom, "from");
        Instant to = parseOptionalInstant(rawTo, "to");
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException(
                    "INVALID_DATE_RANGE",
                    "Le paramètre 'from' doit être antérieur ou égal à 'to'."
            );
        }

        Specification<Prediction> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (sensorId != null) {
                predicates.add(cb.equal(root.get("sensorId"), sensorId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (modelType != null) {
                predicates.add(cb.equal(root.get("modelType"), modelType));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("requestedAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("requestedAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Order.desc("requestedAt"), Sort.Order.desc("id"))
        );
        Page<Prediction> resultPage = archiveService.findAllBySpecification(spec, pageable);
        List<PredictionSummaryResponse> content = resultPage.getContent().stream()
                .map(predictionMapper::toSummary)
                .toList();

        return new PageResponse<>(content, resultPage.getNumber(), resultPage.getSize(), resultPage.getTotalElements());
    }

    private ServiceUnavailableException archiveAndBuild503(
            long sensorId,
            ModelType modelType,
            int horizonMinutes,
            Instant referenceTime,
            Instant requestedAt,
            long t0Nanos,
            String errorCode,
            String requestedBy,
            Exception cause) {
        double totalLatencyMs = elapsedMillis(t0Nanos);
        Prediction failed = archiveService.archiveFailure(
                sensorId,
                modelType,
                horizonMinutes,
                referenceTime,
                requestedAt,
                totalLatencyMs,
                errorCode,
                requestedBy
        );
        if (eventPublisher != null) {
            eventPublisher.publishForecastOutcome(failed);
        }
        return new ServiceUnavailableException(
                errorCode,
                "Échec d'inférence IA (" + errorCode + ") — prévision archivée id=" + failed.getId()
                        + " : " + cause.getMessage(),
                cause
        );
    }

    private static Instant parseAndValidateReferenceTime(String raw, int stepMinutes) {
        Instant instant;
        try {
            instant = OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (DateTimeParseException ex) {
            throw new BadRequestException(
                    "INVALID_REFERENCE_TIME",
                    "Format ISO-8601 invalide pour referenceTime : " + raw
            );
        }

        ZonedDateTime utc = instant.atZone(ZoneOffset.UTC);
        if (utc.getSecond() != 0 || utc.getNano() != 0 || (utc.getMinute() % stepMinutes) != 0) {
            throw new BadRequestException(
                    "INVALID_REFERENCE_TIME",
                    "referenceTime doit être aligné sur un pas de " + stepMinutes + " minutes (secondes = 0)."
            );
        }
        return instant;
    }

    private static Instant parseOptionalInstant(String raw, String paramName) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (DateTimeParseException ex) {
            throw new BadRequestException(
                    "VALIDATION_ERROR",
                    "Format ISO-8601 invalide pour '" + paramName + "' : " + raw
            );
        }
    }

    private static String normalizeRequestedBy(String authUserHeader) {
        if (authUserHeader == null || authUserHeader.isBlank()) {
            return "anonymous";
        }
        String trimmed = authUserHeader.trim();
        return trimmed.length() > 100 ? trimmed.substring(0, 100) : trimmed;
    }

    private static double elapsedMillis(long t0Nanos) {
        double ms = (System.nanoTime() - t0Nanos) / 1_000_000.0;
        return Math.round(ms * 1000.0) / 1000.0;
    }
}
