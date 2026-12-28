package com.urbanflow.trafficforecast.event;

import java.time.Instant;

public record DataImportedEvent(
        Long jobId,
        String fileName,
        String format,
        String status,
        int totalRows,
        int importedRows,
        int rejectedRows,
        Instant finishedAt
) {
}
