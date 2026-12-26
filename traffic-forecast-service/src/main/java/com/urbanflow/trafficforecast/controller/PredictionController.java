package com.urbanflow.trafficforecast.controller;

import com.urbanflow.trafficforecast.dto.ComparisonResponse;
import com.urbanflow.trafficforecast.dto.PageResponse;
import com.urbanflow.trafficforecast.dto.PredictionRequest;
import com.urbanflow.trafficforecast.dto.PredictionResponse;
import com.urbanflow.trafficforecast.dto.PredictionSummaryResponse;
import com.urbanflow.trafficforecast.entity.ModelType;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import com.urbanflow.trafficforecast.service.ComparisonService;
import com.urbanflow.trafficforecast.service.PredictionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/predictions")
@Tag(name = "Predictions", description = "Orchestration, archivage et évaluation des prévisions de trafic")
public class PredictionController {

    private final PredictionService predictionService;
    private final ComparisonService comparisonService;

    public PredictionController(
            PredictionService predictionService,
            ComparisonService comparisonService) {
        this.predictionService = predictionService;
        this.comparisonService = comparisonService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Lancer une prévision (+5, +10, +15 min) pour un capteur et l'archiver")
    public PredictionResponse createPrediction(
            @Valid @RequestBody PredictionRequest request,
            @RequestHeader(value = "X-Auth-User", required = false) String authUser) {
        return predictionService.createPrediction(request, authUser);
    }

    @GetMapping
    @Operation(summary = "Lister les prévisions archivées (filtres optionnels, tri par requestedAt décroissant)")
    public PageResponse<PredictionSummaryResponse> listPredictions(
            @RequestParam(required = false) Long sensorId,
            @RequestParam(required = false) PredictionStatus status,
            @RequestParam(required = false) ModelType modelType,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return predictionService.listPredictions(sensorId, status, modelType, from, to, page, size);
    }

    @GetMapping("/{id}/comparison")
    @Operation(summary = "Comparer une prévision archivée aux observations réelles (MAE, RMSE)")
    public ComparisonResponse comparePrediction(@PathVariable Long id) {
        return comparisonService.comparePrediction(id);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter le détail d'une prévision archivée")
    public PredictionResponse getPrediction(@PathVariable Long id) {
        return predictionService.getPrediction(id);
    }
}
