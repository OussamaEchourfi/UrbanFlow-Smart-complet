package com.urbanflow.trafficdata.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import com.urbanflow.trafficdata.config.DataProperties;
import com.urbanflow.trafficdata.service.ObservationValidator.RawObservationRow;
import com.urbanflow.trafficdata.service.ObservationValidator.ValidationResult;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ObservationValidatorTest {

    private ObservationValidator validator;

    @BeforeEach
    void setUp() {
        validator = new ObservationValidator(new DataProperties());
    }

    @Test
    void speedZeroShouldBeRejected() {
        ValidationResult res = validator.validateSyntaxAndRange(
                new RawObservationRow(2, "1", "2012-05-01T00:00:00Z", "0")
        );
        ValidationResult.Rejected rejected = assertInstanceOf(ValidationResult.Rejected.class, res);
        assertEquals("SPEED_OUT_OF_RANGE", rejected.reason());
    }

    @Test
    void speedOneHundredShouldBeAcceptedAndTimestampNormalizedToUtc() {
        ValidationResult res = validator.validateSyntaxAndRange(
                new RawObservationRow(3, "12", "2012-05-01T02:00:00+02:00", "100")
        );
        ValidationResult.Valid valid = assertInstanceOf(ValidationResult.Valid.class, res);
        assertEquals(12L, valid.row().sensorId());
        assertEquals(Instant.parse("2012-05-01T00:00:00Z"), valid.row().timestamp());
        assertEquals(100.0, valid.row().speed(), 1e-9);
    }

    @Test
    void speedAboveOneHundredShouldBeRejected() {
        ValidationResult res = validator.validateSyntaxAndRange(
                new RawObservationRow(4, "1", "2012-05-01T00:00:00Z", "100.1")
        );
        ValidationResult.Rejected rejected = assertInstanceOf(ValidationResult.Rejected.class, res);
        assertEquals("SPEED_OUT_OF_RANGE", rejected.reason());
    }

    @Test
    void unreadableTimestampShouldBeRejected() {
        ValidationResult res = validator.validateSyntaxAndRange(
                new RawObservationRow(5, "1", "not-an-iso-date", "55.4")
        );
        ValidationResult.Rejected rejected = assertInstanceOf(ValidationResult.Rejected.class, res);
        assertEquals("INVALID_TIMESTAMP", rejected.reason());
    }
}
