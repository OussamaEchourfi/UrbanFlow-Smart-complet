package com.urbanflow.roadnetwork.service;

import com.urbanflow.roadnetwork.dto.NeighborResponse;
import com.urbanflow.roadnetwork.dto.PageResponse;
import com.urbanflow.roadnetwork.dto.SensorRequest;
import com.urbanflow.roadnetwork.dto.SensorResponse;
import com.urbanflow.roadnetwork.entity.Sensor;
import com.urbanflow.roadnetwork.exception.BadRequestException;
import com.urbanflow.roadnetwork.exception.ConflictException;
import com.urbanflow.roadnetwork.exception.ResourceNotFoundException;
import com.urbanflow.roadnetwork.mapper.EdgeMapper;
import com.urbanflow.roadnetwork.mapper.SensorMapper;
import com.urbanflow.roadnetwork.repository.EdgeRepository;
import com.urbanflow.roadnetwork.repository.SensorRepository;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SensorService {

    private static final int MAX_PAGE_SIZE = 500;

    private final SensorRepository sensorRepository;
    private final EdgeRepository edgeRepository;
    private final SensorMapper sensorMapper;
    private final EdgeMapper edgeMapper;

    public SensorService(
            SensorRepository sensorRepository,
            EdgeRepository edgeRepository,
            SensorMapper sensorMapper,
            EdgeMapper edgeMapper) {
        this.sensorRepository = sensorRepository;
        this.edgeRepository = edgeRepository;
        this.sensorMapper = sensorMapper;
        this.edgeMapper = edgeMapper;
    }

    @Transactional
    public SensorResponse createSensor(SensorRequest request) {
        if (sensorRepository.existsByExternalId(request.externalId())) {
            throw new ConflictException(
                    "SENSOR_ALREADY_EXISTS",
                    "Un capteur avec externalId=" + request.externalId() + " existe déjà."
            );
        }
        Sensor saved = sensorRepository.save(sensorMapper.toEntity(request));
        return sensorMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<SensorResponse> listSensors(int page, int size, Boolean active) {
        if (page < 0) {
            throw new BadRequestException("VALIDATION_ERROR", "Le paramètre page doit être >= 0.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException(
                    "VALIDATION_ERROR",
                    "Le paramètre size doit être compris entre 1 et " + MAX_PAGE_SIZE + "."
            );
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "externalId"));
        Page<Sensor> sensorPage = (active == null)
                ? sensorRepository.findAll(pageable)
                : sensorRepository.findByActive(active, pageable);

        List<SensorResponse> content = sensorPage.getContent().stream()
                .map(sensorMapper::toResponse)
                .toList();

        return new PageResponse<>(
                content,
                sensorPage.getNumber(),
                sensorPage.getSize(),
                sensorPage.getTotalElements()
        );
    }

    @Transactional(readOnly = true)
    public SensorResponse getSensor(Long id) {
        Sensor sensor = findSensorOrThrow(id);
        return sensorMapper.toResponse(sensor);
    }

    @Transactional
    public SensorResponse updateSensor(Long id, SensorRequest request) {
        Sensor sensor = findSensorOrThrow(id);
        if (sensorRepository.existsByExternalIdAndIdNot(request.externalId(), id)) {
            throw new ConflictException(
                    "SENSOR_ALREADY_EXISTS",
                    "Un autre capteur utilise déjà externalId=" + request.externalId() + "."
            );
        }
        sensorMapper.updateEntity(sensor, request);
        Sensor saved = sensorRepository.save(sensor);
        return sensorMapper.toResponse(saved);
    }

    @Transactional
    public void deleteSensor(Long id) {
        Sensor sensor = findSensorOrThrow(id);
        sensor.setActive(false);
        sensorRepository.save(sensor);
    }

    @Transactional(readOnly = true)
    public List<NeighborResponse> getNeighbors(Long id) {
        findSensorOrThrow(id);
        return edgeRepository.findActiveOutgoingEdgesBySourceId(id).stream()
                .map(edgeMapper::toNeighborResponse)
                .toList();
    }

    private Sensor findSensorOrThrow(Long id) {
        return sensorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "SENSOR_NOT_FOUND",
                        "Capteur introuvable : id=" + id
                ));
    }
}
