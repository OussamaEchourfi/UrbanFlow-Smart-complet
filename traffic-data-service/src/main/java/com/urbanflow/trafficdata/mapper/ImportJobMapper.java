package com.urbanflow.trafficdata.mapper;

import com.urbanflow.trafficdata.dto.ImportRejectionResponse;
import com.urbanflow.trafficdata.dto.ImportResponse;
import com.urbanflow.trafficdata.entity.ImportJob;
import com.urbanflow.trafficdata.entity.ImportRejection;
import org.springframework.stereotype.Component;

@Component
public class ImportJobMapper {

    public ImportResponse toResponse(ImportJob entity) {
        return new ImportResponse(
                entity.getId(),
                entity.getFileName(),
                entity.getFormat(),
                entity.getStatus(),
                entity.getTotalRows(),
                entity.getImportedRows(),
                entity.getRejectedRows(),
                entity.getStartedAt(),
                entity.getFinishedAt()
        );
    }

    public ImportRejectionResponse toRejectionResponse(ImportRejection entity) {
        return new ImportRejectionResponse(
                entity.getId(),
                entity.getLineNumber(),
                entity.getReason()
        );
    }
}
