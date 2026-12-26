package com.urbanflow.trafficdata.repository;

import com.urbanflow.trafficdata.entity.Observation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ObservationRepository extends JpaRepository<Observation, Long> {

    Page<Observation> findBySensorId(Long sensorId, Pageable pageable);

    Page<Observation> findBySensorIdAndTimestampGreaterThanEqual(
            Long sensorId,
            Instant from,
            Pageable pageable
    );

    Page<Observation> findBySensorIdAndTimestampLessThanEqual(
            Long sensorId,
            Instant to,
            Pageable pageable
    );

    Page<Observation> findBySensorIdAndTimestampBetween(
            Long sensorId,
            Instant from,
            Instant to,
            Pageable pageable
    );

    @Query("SELECT MAX(o.timestamp) FROM Observation o")
    Optional<Instant> findMaxTimestamp();

    @Query("""
            SELECT o FROM Observation o
            WHERE o.timestamp >= :start AND o.timestamp <= :end
            ORDER BY o.sensorId ASC, o.timestamp ASC
            """)
    List<Observation> findAllInPeriod(
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    @Query("""
            SELECT MIN(o.timestamp), MAX(o.timestamp), COUNT(DISTINCT o.sensorId), COUNT(o)
            FROM Observation o
            """)
    List<Object[]> computeSummaryAggregates();
}
