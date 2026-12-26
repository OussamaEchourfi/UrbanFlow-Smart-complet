package com.urbanflow.trafficdata.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.urbanflow.trafficdata.entity.FileFormat;
import com.urbanflow.trafficdata.exception.BadRequestException;
import com.urbanflow.trafficdata.service.ObservationValidator.RawObservationRow;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class ObservationFileParserTest {

    private final ObservationFileParser parser = new ObservationFileParser();

    @Test
    void shouldParseCsvWithReorderedCaseInsensitiveColumns() throws Exception {
        String csv = """
                Speed , TIMESTAMP , SensorId
                62.5,2012-05-01T00:00:00Z,1
                58.1,2012-05-01T00:05:00Z,2
                """;
        List<RawObservationRow> rows = new ArrayList<>();
        AtomicBoolean headerOk = new AtomicBoolean(false);

        parser.parseStream(
                new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)),
                FileFormat.CSV,
                () -> headerOk.set(true),
                rows::add
        );

        assertTrue(headerOk.get());
        assertEquals(2, rows.size());
        assertEquals("1", rows.get(0).sensorId());
        assertEquals("2012-05-01T00:00:00Z", rows.get(0).timestamp());
        assertEquals("62.5", rows.get(0).speed());
        assertEquals(2, rows.get(0).lineNumber());
    }

    @Test
    void shouldParseJsonArrayInStreamingMode() throws Exception {
        String json = """
                [
                  {"sensorId": 3, "timestamp": "2012-05-01T00:00:00Z", "speed": 64.2},
                  {"sensorId": 4, "timestamp": "2012-05-01T00:05:00Z", "speed": 59.8}
                ]
                """;
        List<RawObservationRow> rows = new ArrayList<>();

        parser.parseStream(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)),
                FileFormat.JSON,
                null,
                rows::add
        );

        assertEquals(2, rows.size());
        assertEquals("3", rows.get(0).sensorId());
        assertEquals("64.2", rows.get(0).speed());
        assertEquals("4", rows.get(1).sensorId());
    }

    @Test
    void shouldThrowMissingColumnsWhenSpeedColumnIsAbsent() {
        String csv = """
                sensorId,timestamp
                1,2012-05-01T00:00:00Z
                """;

        BadRequestException ex = assertThrows(
                BadRequestException.class,
                () -> parser.parseStream(
                        new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)),
                        FileFormat.CSV,
                        null,
                        row -> {
                        }
                )
        );
        assertEquals("MISSING_COLUMNS", ex.getCode());
    }
}
