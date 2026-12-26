package com.urbanflow.trafficdata.dto;

public record ImportRejectionResponse(
        Long id,
        int lineNumber,
        String reason
) {
}
