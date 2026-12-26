package com.urbanflow.trafficdata.dto;

import com.urbanflow.trafficdata.entity.FileFormat;
import com.urbanflow.trafficdata.entity.ImportStatus;
import java.time.Instant;

public record ImportResponse(
        Long jobId,
        String fileName,
        FileFormat format,
        ImportStatus status,
        int totalRows,
        int importedRows,
        int rejectedRows,
        Instant startedAt,
        Instant finishedAt
) {
}
