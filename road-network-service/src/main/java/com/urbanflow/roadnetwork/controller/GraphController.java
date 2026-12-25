package com.urbanflow.roadnetwork.controller;

import com.urbanflow.roadnetwork.dto.AdjacencyResponse;
import com.urbanflow.roadnetwork.dto.GraphImportRequest;
import com.urbanflow.roadnetwork.dto.GraphResponse;
import com.urbanflow.roadnetwork.service.GraphService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/graph")
@Tag(name = "Graph", description = "Import du graphe PeMSD7 et matrice d'adjacence normalisée")
public class GraphController {

    private final GraphService graphService;

    public GraphController(GraphService graphService) {
        this.graphService = graphService;
    }

    @PostMapping("/import")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Importer les capteurs et reconstruire les arêtes par seuil gaussien")
    public GraphResponse importGraph(@Valid @RequestBody GraphImportRequest request) {
        return graphService.importGraph(request);
    }

    @GetMapping
    @Operation(summary = "Consulter le graphe des capteurs actifs et de leurs arêtes")
    public GraphResponse getActiveGraph() {
        return graphService.getActiveGraph();
    }

    @GetMapping("/adjacency")
    @Operation(summary = "Calculer la matrice d'adjacence normalisée symétrique D^(-1/2)(A+I)D^(-1/2)")
    public AdjacencyResponse getAdjacency() {
        return graphService.getAdjacency();
    }
}
