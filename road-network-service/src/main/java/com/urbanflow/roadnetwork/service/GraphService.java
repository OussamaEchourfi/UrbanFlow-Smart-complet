package com.urbanflow.roadnetwork.service;

import com.urbanflow.roadnetwork.config.GraphProperties;
import com.urbanflow.roadnetwork.dto.AdjacencyResponse;
import com.urbanflow.roadnetwork.dto.EdgeResponse;
import com.urbanflow.roadnetwork.dto.GraphImportRequest;
import com.urbanflow.roadnetwork.dto.GraphResponse;
import com.urbanflow.roadnetwork.dto.SensorResponse;
import com.urbanflow.roadnetwork.entity.Edge;
import com.urbanflow.roadnetwork.entity.Sensor;
import com.urbanflow.roadnetwork.exception.BadRequestException;
import com.urbanflow.roadnetwork.exception.ConflictException;
import com.urbanflow.roadnetwork.mapper.EdgeMapper;
import com.urbanflow.roadnetwork.mapper.SensorMapper;
import com.urbanflow.roadnetwork.repository.EdgeRepository;
import com.urbanflow.roadnetwork.repository.SensorRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GraphService {

    private final SensorRepository sensorRepository;
    private final EdgeRepository edgeRepository;
    private final SensorMapper sensorMapper;
    private final EdgeMapper edgeMapper;
    private final GraphProperties graphProperties;
    private final AdjacencyCalculator adjacencyCalculator = new AdjacencyCalculator();

    public GraphService(
            SensorRepository sensorRepository,
            EdgeRepository edgeRepository,
            SensorMapper sensorMapper,
            EdgeMapper edgeMapper,
            GraphProperties graphProperties) {
        this.sensorRepository = sensorRepository;
        this.edgeRepository = edgeRepository;
        this.sensorMapper = sensorMapper;
        this.edgeMapper = edgeMapper;
        this.graphProperties = graphProperties;
    }

    @Transactional
    public GraphResponse importGraph(GraphImportRequest request) {
        if (request == null || request.externalIds() == null || request.externalIds().length == 0) {
            throw new BadRequestException(
                    "INVALID_GRAPH_IMPORT",
                    "La liste externalIds ne peut pas être vide."
            );
        }

        int[] externalIds = request.externalIds();
        int n = externalIds.length;

        Set<Integer> uniqueExternalIds = new HashSet<>(n * 2);
        for (int extId : externalIds) {
            if (!uniqueExternalIds.add(extId)) {
                throw new BadRequestException(
                        "INVALID_GRAPH_IMPORT",
                        "Doublon détecté dans externalIds : " + extId
                );
            }
        }

        double[][] distances = request.distances();
        if (distances == null || distances.length != n) {
            throw new BadRequestException(
                    "INVALID_GRAPH_IMPORT",
                    "La matrice distances doit être de taille " + n + "x" + n + "."
            );
        }
        for (int i = 0; i < n; i++) {
            if (distances[i] == null || distances[i].length != n) {
                throw new BadRequestException(
                        "INVALID_GRAPH_IMPORT",
                        "La matrice distances doit être carrée de taille " + n + "x" + n + "."
                );
            }
            for (int j = 0; j < n; j++) {
                double d = distances[i][j];
                if (!Double.isFinite(d) || d < 0.0) {
                    throw new BadRequestException(
                            "INVALID_GRAPH_IMPORT",
                            "Distance invalide (négative, NaN ou infinie) à la position (" + i + ", " + j + ")."
                    );
                }
            }
        }

        double sigma = request.sigma() != null ? request.sigma() : graphProperties.getSigma();
        if (!Double.isFinite(sigma) || sigma <= 0.0) {
            throw new BadRequestException(
                    "INVALID_GRAPH_IMPORT",
                    "Le paramètre sigma doit être un réel strictement positif."
            );
        }

        double epsilon = request.epsilon() != null ? request.epsilon() : graphProperties.getEpsilon();
        if (!Double.isFinite(epsilon) || epsilon <= 0.0 || epsilon > 1.0) {
            throw new BadRequestException(
                    "INVALID_GRAPH_IMPORT",
                    "Le paramètre epsilon doit appartenir à l'intervalle ]0, 1]."
            );
        }

        // Création des capteurs manquants dans l'ordre croissant d'externalId (ids 1..n sur base neuve)
        List<Sensor> existingSensors = sensorRepository.findByExternalIdIn(uniqueExternalIds);
        Map<Integer, Sensor> sensorByExternalId = new HashMap<>(n * 2);
        for (Sensor s : existingSensors) {
            sensorByExternalId.put(s.getExternalId(), s);
        }

        int[] sortedExternalIds = Arrays.stream(externalIds).sorted().toArray();
        for (int extId : sortedExternalIds) {
            Sensor sensor = sensorByExternalId.get(extId);
            if (sensor == null) {
                Sensor created = sensorRepository.save(
                        new Sensor(extId, "Sensor " + extId, null, null, true)
                );
                sensorByExternalId.put(extId, created);
            } else if (!sensor.isActive()) {
                sensor.setActive(true);
                sensorRepository.save(sensor);
            }
        }
        sensorRepository.flush();

        // Remplacement complet des arêtes existantes
        edgeRepository.deleteAllInBatch();
        edgeRepository.flush();

        // Construction orientée paire par paire (sans symétrisation forcée si distances asymétrique)
        List<Edge> edgesToCreate = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Sensor source = sensorByExternalId.get(externalIds[i]);
            for (int j = 0; j < n; j++) {
                if (i == j) {
                    continue;
                }
                double dist = distances[i][j];
                double kernel = adjacencyCalculator.computeGaussianWeight(dist, sigma);
                if (adjacencyCalculator.passesThreshold(kernel, epsilon)) {
                    Sensor target = sensorByExternalId.get(externalIds[j]);
                    edgesToCreate.add(new Edge(source, target, dist, kernel));
                }
            }
        }

        List<Edge> savedEdges = edgeRepository.saveAll(edgesToCreate);
        edgeRepository.flush();

        List<SensorResponse> sensorResponses = Arrays.stream(sortedExternalIds)
                .mapToObj(sensorByExternalId::get)
                .map(sensorMapper::toResponse)
                .toList();

        List<EdgeResponse> edgeResponses = savedEdges.stream()
                .sorted(Comparator
                        .comparing((Edge e) -> e.getSource().getExternalId())
                        .thenComparing(e -> e.getTarget().getExternalId()))
                .map(edgeMapper::toResponse)
                .toList();

        return new GraphResponse(sensorResponses, edgeResponses);
    }

    @Transactional(readOnly = true)
    public GraphResponse getActiveGraph() {
        List<SensorResponse> sensors = sensorRepository.findByActiveTrueOrderByExternalIdAsc().stream()
                .map(sensorMapper::toResponse)
                .toList();
        List<EdgeResponse> edges = edgeRepository.findAllBetweenActiveSensors().stream()
                .map(edgeMapper::toResponse)
                .toList();
        return new GraphResponse(sensors, edges);
    }

    @Transactional(readOnly = true)
    public AdjacencyResponse getAdjacency() {
        List<Sensor> activeSensors = sensorRepository.findByActiveTrueOrderByExternalIdAsc();
        if (activeSensors.isEmpty()) {
            throw new ConflictException(
                    "GRAPH_EMPTY",
                    "Le graphe est vide : aucun capteur actif."
            );
        }

        List<Long> sensorIds = activeSensors.stream().map(Sensor::getId).toList();
        List<Integer> externalIds = activeSensors.stream().map(Sensor::getExternalId).toList();

        List<AdjacencyCalculator.DirectedEdge> directedEdges = edgeRepository.findAllBetweenActiveSensors().stream()
                .map(e -> new AdjacencyCalculator.DirectedEdge(e.getSource().getId(), e.getTarget().getId()))
                .toList();

        double[][] values = adjacencyCalculator.computeNormalizedAdjacency(sensorIds, directedEdges);
        return new AdjacencyResponse(
                sensorIds,
                externalIds,
                values,
                AdjacencyCalculator.NORMALIZATION_CONVENTION
        );
    }
}
