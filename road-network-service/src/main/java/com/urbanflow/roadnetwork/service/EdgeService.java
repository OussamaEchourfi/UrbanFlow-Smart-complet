package com.urbanflow.roadnetwork.service;

import com.urbanflow.roadnetwork.config.GraphProperties;
import com.urbanflow.roadnetwork.dto.EdgeRequest;
import com.urbanflow.roadnetwork.dto.EdgeResponse;
import com.urbanflow.roadnetwork.entity.Edge;
import com.urbanflow.roadnetwork.entity.Sensor;
import com.urbanflow.roadnetwork.exception.BadRequestException;
import com.urbanflow.roadnetwork.exception.ConflictException;
import com.urbanflow.roadnetwork.exception.ResourceNotFoundException;
import com.urbanflow.roadnetwork.mapper.EdgeMapper;
import com.urbanflow.roadnetwork.repository.EdgeRepository;
import com.urbanflow.roadnetwork.repository.SensorRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EdgeService {

    private final EdgeRepository edgeRepository;
    private final SensorRepository sensorRepository;
    private final EdgeMapper edgeMapper;
    private final GraphProperties graphProperties;
    private final AdjacencyCalculator adjacencyCalculator = new AdjacencyCalculator();

    public EdgeService(
            EdgeRepository edgeRepository,
            SensorRepository sensorRepository,
            EdgeMapper edgeMapper,
            GraphProperties graphProperties) {
        this.edgeRepository = edgeRepository;
        this.sensorRepository = sensorRepository;
        this.edgeMapper = edgeMapper;
        this.graphProperties = graphProperties;
    }

    @Transactional
    public EdgeResponse createEdge(EdgeRequest request) {
        if (request.sourceId().equals(request.targetId())) {
            throw new BadRequestException(
                    "INVALID_EDGE",
                    "sourceId et targetId doivent être différents."
            );
        }
        double distance = request.distance();
        if (!Double.isFinite(distance) || distance <= 0.0) {
            throw new BadRequestException(
                    "INVALID_EDGE",
                    "La distance doit être un nombre fini strictement positif."
            );
        }

        Sensor source = sensorRepository.findById(request.sourceId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "SENSOR_NOT_FOUND",
                        "Capteur source introuvable : id=" + request.sourceId()
                ));
        Sensor target = sensorRepository.findById(request.targetId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "SENSOR_NOT_FOUND",
                        "Capteur cible introuvable : id=" + request.targetId()
                ));

        if (edgeRepository.existsBySourceIdAndTargetId(source.getId(), target.getId())) {
            throw new ConflictException(
                    "EDGE_ALREADY_EXISTS",
                    "Une arête existe déjà entre sourceId=" + source.getId() + " et targetId=" + target.getId()
            );
        }

        double weight = adjacencyCalculator.computeGaussianWeight(distance, graphProperties.getSigma());
        if (weight <= 0.0 || weight > 1.0) {
            throw new BadRequestException(
                    "INVALID_EDGE",
                    "La distance fournie produit un poids hors de l'intervalle ]0, 1]."
            );
        }

        Edge saved = edgeRepository.save(new Edge(source, target, distance, weight));
        return edgeMapper.toResponse(saved);
    }

    @Transactional
    public void deleteEdge(Long id) {
        if (!edgeRepository.existsById(id)) {
            throw new ResourceNotFoundException(
                    "EDGE_NOT_FOUND",
                    "Arête introuvable : id=" + id
            );
        }
        edgeRepository.deleteById(id);
    }
}
