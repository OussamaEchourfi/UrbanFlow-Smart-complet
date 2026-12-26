package com.urbanflow.trafficforecast.repository;

import com.urbanflow.trafficforecast.entity.Comparison;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ComparisonRepository extends JpaRepository<Comparison, Long> {

    Optional<Comparison> findByPredictionId(Long predictionId);
}
