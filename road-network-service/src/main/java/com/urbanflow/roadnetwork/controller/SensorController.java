package com.urbanflow.roadnetwork.controller;

import com.urbanflow.roadnetwork.dto.NeighborResponse;
import com.urbanflow.roadnetwork.dto.PageResponse;
import com.urbanflow.roadnetwork.dto.SensorRequest;
import com.urbanflow.roadnetwork.dto.SensorResponse;
import com.urbanflow.roadnetwork.service.SensorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sensors")
@Tag(name = "Sensors", description = "Gestion des capteurs routiers PeMSD7")
public class SensorController {

    private final SensorService sensorService;

    public SensorController(SensorService sensorService) {
        this.sensorService = sensorService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer un capteur routier")
    public SensorResponse createSensor(@Valid @RequestBody SensorRequest request) {
        return sensorService.createSensor(request);
    }

    @GetMapping
    @Operation(summary = "Lister les capteurs (paginé, trié par externalId croissant)")
    public PageResponse<SensorResponse> listSensors(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size,
            @RequestParam(required = false) Boolean active) {
        return sensorService.listSensors(page, size, active);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter un capteur par son identifiant")
    public SensorResponse getSensor(@PathVariable Long id) {
        return sensorService.getSensor(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mettre à jour un capteur")
    public SensorResponse updateSensor(
            @PathVariable Long id,
            @Valid @RequestBody SensorRequest request) {
        return sensorService.updateSensor(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Suppression logique d'un capteur (active = false)")
    public void deleteSensor(@PathVariable Long id) {
        sensorService.deleteSensor(id);
    }

    @GetMapping("/{id}/neighbors")
    @Operation(summary = "Lister les voisins sortants d'un capteur par distance croissante")
    public List<NeighborResponse> getNeighbors(@PathVariable Long id) {
        return sensorService.getNeighbors(id);
    }
}
