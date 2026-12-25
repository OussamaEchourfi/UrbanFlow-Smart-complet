package com.urbanflow.roadnetwork.repository;

import com.urbanflow.roadnetwork.entity.Sensor;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SensorRepository extends JpaRepository<Sensor, Long> {

    boolean existsByExternalId(Integer externalId);

    boolean existsByExternalIdAndIdNot(Integer externalId, Long id);

    Page<Sensor> findByActive(boolean active, Pageable pageable);

    List<Sensor> findByActiveTrueOrderByExternalIdAsc();

    List<Sensor> findByExternalIdIn(Collection<Integer> externalIds);
}
