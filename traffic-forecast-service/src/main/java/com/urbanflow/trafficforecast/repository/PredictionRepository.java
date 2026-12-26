package com.urbanflow.trafficforecast.repository;

import com.urbanflow.trafficforecast.entity.Prediction;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PredictionRepository extends JpaRepository<Prediction, Long>, JpaSpecificationExecutor<Prediction> {

    @EntityGraph(attributePaths = "values")
    Optional<Prediction> findWithValuesById(Long id);
}
