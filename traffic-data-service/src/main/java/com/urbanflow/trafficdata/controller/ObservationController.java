package com.urbanflow.trafficdata.controller;

import com.urbanflow.trafficdata.dto.ObservationResponse;
import com.urbanflow.trafficdata.dto.ObservationSummaryResponse;
import com.urbanflow.trafficdata.dto.PageResponse;
import com.urbanflow.trafficdata.dto.WindowResponse;
import com.urbanflow.trafficdata.service.ObservationService;
import com.urbanflow.trafficdata.service.WindowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/observations")
@Tag(name = "Observations", description = "Historique par capteur, résumé global et fenêtre glissante")
public class ObservationController {

    private final ObservationService observationService;
    private final WindowService windowService;

    public ObservationController(
            ObservationService observationService,
            WindowService windowService) {
        this.observationService = observationService;
        this.windowService = windowService;
    }

    @GetMapping("/window")
    @Operation(summary = "Extraire une fenêtre glissante complète (size x nSensors) de vitesses brutes")
    public WindowResponse getWindow(
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String end) {
        return windowService.getWindow(size, end);
    }

    @GetMapping("/summary")
    @Operation(summary = "Résumé global des observations présentes en base")
    public ObservationSummaryResponse getSummary() {
        return observationService.getSummary();
    }

    @GetMapping("/{sensorId}")
    @Operation(summary = "Consulter l'historique paginé des observations d'un capteur")
    public PageResponse<ObservationResponse> getObservationsBySensor(
            @PathVariable Long sensorId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "500") int size) {
        return observationService.getObservationsBySensor(sensorId, from, to, page, size);
    }
}
