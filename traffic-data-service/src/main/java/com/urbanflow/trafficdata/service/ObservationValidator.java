package com.urbanflow.trafficdata.service;

import com.urbanflow.trafficdata.config.DataProperties;
import com.urbanflow.trafficdata.repository.ObservationBulkWriter.ValidObservationRow;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import org.springframework.stereotype.Component;

@Component
public class ObservationValidator {

    public record RawObservationRow(int lineNumber, String sensorId, String timestamp, String speed) {
    }

    public sealed interface ValidationResult {
        record Valid(ValidObservationRow row) implements ValidationResult {
        }

        record Rejected(int lineNumber, String reason) implements ValidationResult {
        }
    }

    private final DataProperties dataProperties;

    public ObservationValidator(DataProperties dataProperties) {
        this.dataProperties = dataProperties;
    }

    public ValidationResult validateSyntaxAndRange(RawObservationRow raw) {
        int line = raw.lineNumber();

        if (raw.sensorId() == null || raw.sensorId().isBlank()) {
            return new ValidationResult.Rejected(line, "INVALID_SENSOR_ID");
        }
        long sensorId;
        try {
            sensorId = Long.parseLong(raw.sensorId().trim());
            if (sensorId <= 0L) {
                return new ValidationResult.Rejected(line, "INVALID_SENSOR_ID");
            }
        } catch (NumberFormatException ex) {
            return new ValidationResult.Rejected(line, "INVALID_SENSOR_ID");
        }

        if (raw.timestamp() == null || raw.timestamp().isBlank()) {
            return new ValidationResult.Rejected(line, "INVALID_TIMESTAMP");
        }
        Instant timestamp;
        try {
            timestamp = parseIsoTimestampToUtc(raw.timestamp().trim());
        } catch (DateTimeParseException ex) {
            return new ValidationResult.Rejected(line, "INVALID_TIMESTAMP");
        }

        if (raw.speed() == null || raw.speed().isBlank()) {
            return new ValidationResult.Rejected(line, "INVALID_SPEED");
        }
        double speed;
        try {
            speed = Double.parseDouble(raw.speed().trim());
            if (!Double.isFinite(speed)) {
                return new ValidationResult.Rejected(line, "INVALID_SPEED");
            }
        } catch (NumberFormatException ex) {
            return new ValidationResult.Rejected(line, "INVALID_SPEED");
        }

        double minExclusive = dataProperties.getMinSpeedExclusive();
        double maxInclusive = dataProperties.getMaxSpeed();
        if (speed <= minExclusive || speed > maxInclusive) {
            return new ValidationResult.Rejected(line, "SPEED_OUT_OF_RANGE");
        }

        return new ValidationResult.Valid(new ValidObservationRow(line, sensorId, timestamp, speed));
    }

    public static Instant parseIsoTimestampToUtc(String value) {
        return OffsetDateTime.parse(value).toInstant();
    }
}
