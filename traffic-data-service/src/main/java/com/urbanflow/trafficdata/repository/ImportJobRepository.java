package com.urbanflow.trafficdata.repository;

import com.urbanflow.trafficdata.entity.ImportJob;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportJobRepository extends JpaRepository<ImportJob, Long> {
}
