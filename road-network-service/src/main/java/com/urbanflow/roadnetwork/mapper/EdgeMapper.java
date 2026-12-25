package com.urbanflow.roadnetwork.mapper;

import com.urbanflow.roadnetwork.dto.EdgeResponse;
import com.urbanflow.roadnetwork.dto.NeighborResponse;
import com.urbanflow.roadnetwork.entity.Edge;
import org.springframework.stereotype.Component;

@Component
public class EdgeMapper {

    public EdgeResponse toResponse(Edge entity) {
        return new EdgeResponse(
                entity.getId(),
                entity.getSource().getId(),
                entity.getTarget().getId(),
                entity.getDistance(),
                entity.getWeight()
        );
    }

    public NeighborResponse toNeighborResponse(Edge entity) {
        return new NeighborResponse(
                entity.getTarget().getId(),
                entity.getDistance(),
                entity.getWeight()
        );
    }
}
