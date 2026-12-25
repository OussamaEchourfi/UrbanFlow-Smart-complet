package com.urbanflow.roadnetwork.mapper;

import com.urbanflow.roadnetwork.dto.SensorRequest;
import com.urbanflow.roadnetwork.dto.SensorResponse;
import com.urbanflow.roadnetwork.entity.Sensor;
import org.springframework.stereotype.Component;

@Component
public class SensorMapper {

    public Sensor toEntity(SensorRequest request) {
        String name = request.name() != null ? request.name() : "Sensor " + request.externalId();
        return new Sensor(
                request.externalId(),
                name,
                request.displayX(),
                request.displayY(),
                true
        );
    }

    public void updateEntity(Sensor entity, SensorRequest request) {
        entity.setExternalId(request.externalId());
        entity.setName(request.name());
        entity.setDisplayX(request.displayX());
        entity.setDisplayY(request.displayY());
    }

    public SensorResponse toResponse(Sensor entity) {
        return new SensorResponse(
                entity.getId(),
                entity.getExternalId(),
                entity.getName(),
                entity.getDisplayX(),
                entity.getDisplayY(),
                entity.isActive()
        );
    }
}
