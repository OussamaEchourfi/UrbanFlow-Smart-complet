package com.urbanflow.trafficdata.mapper;

import com.urbanflow.trafficdata.dto.ObservationResponse;
import com.urbanflow.trafficdata.entity.Observation;
import org.springframework.stereotype.Component;

@Component
public class ObservationMapper {

    public ObservationResponse toResponse(Observation entity) {
        return new ObservationResponse(
                entity.getSensorId(),
                entity.getTimestamp(),
                entity.getSpeed()
        );
    }
}
