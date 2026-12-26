package com.urbanflow.trafficdata.repository;

import com.urbanflow.trafficdata.entity.ImportRejection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportRejectionRepository extends JpaRepository<ImportRejection, Long> {

    Page<ImportRejection> findByImportJobId(Long importJobId, Pageable pageable);
}
