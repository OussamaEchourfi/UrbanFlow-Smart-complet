package com.urbanflow.roadnetwork.repository;

import com.urbanflow.roadnetwork.entity.Edge;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EdgeRepository extends JpaRepository<Edge, Long> {

    boolean existsBySourceIdAndTargetId(Long sourceId, Long targetId);

    @Query("""
            SELECT e FROM Edge e
            JOIN FETCH e.source s
            JOIN FETCH e.target t
            WHERE s.id = :sourceId AND t.active = true
            ORDER BY e.distance ASC, t.id ASC
            """)
    List<Edge> findActiveOutgoingEdgesBySourceId(@Param("sourceId") Long sourceId);

    @Query("""
            SELECT e FROM Edge e
            JOIN FETCH e.source s
            JOIN FETCH e.target t
            WHERE s.active = true AND t.active = true
            ORDER BY s.externalId ASC, t.externalId ASC
            """)
    List<Edge> findAllBetweenActiveSensors();
}
