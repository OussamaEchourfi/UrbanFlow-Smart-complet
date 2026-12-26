package com.urbanflow.trafficdata.service;

import com.urbanflow.trafficdata.entity.FileFormat;
import com.urbanflow.trafficdata.entity.ImportJob;
import com.urbanflow.trafficdata.entity.ImportRejection;
import com.urbanflow.trafficdata.entity.ImportStatus;
import com.urbanflow.trafficdata.repository.ImportJobRepository;
import com.urbanflow.trafficdata.repository.ImportRejectionRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ImportJobTxService {

    private final ImportJobRepository importJobRepository;
    private final ImportRejectionRepository importRejectionRepository;

    public ImportJobTxService(
            ImportJobRepository importJobRepository,
            ImportRejectionRepository importRejectionRepository) {
        this.importJobRepository = importJobRepository;
        this.importRejectionRepository = importRejectionRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ImportJob createRunningJob(String fileName, FileFormat format) {
        ImportJob job = new ImportJob(fileName, format, ImportStatus.RUNNING, Instant.now());
        return importJobRepository.saveAndFlush(job);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveRejections(List<ImportRejection> rejections) {
        if (rejections != null && !rejections.isEmpty()) {
            importRejectionRepository.saveAll(rejections);
            importRejectionRepository.flush();
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ImportJob markCompleted(long jobId, int totalRows, int importedRows, int rejectedRows) {
        ImportJob job = importJobRepository.findById(jobId)
                .orElseThrow(() -> new IllegalStateException("ImportJob introuvable : " + jobId));
        job.setStatus(ImportStatus.COMPLETED);
        job.setTotalRows(totalRows);
        job.setImportedRows(importedRows);
        job.setRejectedRows(rejectedRows);
        job.setFinishedAt(Instant.now());
        return importJobRepository.saveAndFlush(job);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ImportJob markFailed(long jobId, int totalRows, int importedRows, int rejectedRows) {
        ImportJob job = importJobRepository.findById(jobId)
                .orElseThrow(() -> new IllegalStateException("ImportJob introuvable : " + jobId));
        job.setStatus(ImportStatus.FAILED);
        job.setTotalRows(totalRows);
        job.setImportedRows(importedRows);
        job.setRejectedRows(rejectedRows);
        job.setFinishedAt(Instant.now());
        return importJobRepository.saveAndFlush(job);
    }
}
