package com.urbanflow.roadnetwork.controller;

import com.urbanflow.roadnetwork.dto.EdgeRequest;
import com.urbanflow.roadnetwork.dto.EdgeResponse;
import com.urbanflow.roadnetwork.service.EdgeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/edges")
@Tag(name = "Edges", description = "Gestion unitaire des arêtes du graphe routier")
public class EdgeController {

    private final EdgeService edgeService;

    public EdgeController(EdgeService edgeService) {
        this.edgeService = edgeService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer une arête pondérée par noyau gaussien")
    public EdgeResponse createEdge(@Valid @RequestBody EdgeRequest request) {
        return edgeService.createEdge(request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une arête")
    public void deleteEdge(@PathVariable Long id) {
        edgeService.deleteEdge(id);
    }
}
