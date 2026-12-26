package com.urbanflow.trafficdata.repository;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ObservationBulkWriter {

    public record ValidObservationRow(int lineNumber, long sensorId, Instant timestamp, double speed) {
    }

    private static final String UNNEST_INSERT_SQL = """
            INSERT INTO observation(import_job_id, sensor_id, timestamp, speed)
            SELECT ?, * FROM unnest(?::bigint[], ?::timestamptz[], ?::float8[])
            ON CONFLICT (sensor_id, timestamp) DO NOTHING
            """;

    private final JdbcTemplate jdbcTemplate;

    public ObservationBulkWriter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int writeBatch(long importJobId, List<ValidObservationRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }

        int n = rows.size();
        Long[] sensorIds = new Long[n];
        String[] timestamps = new String[n];
        Double[] speeds = new Double[n];

        for (int i = 0; i < n; i++) {
            ValidObservationRow row = rows.get(i);
            sensorIds[i] = row.sensorId();
            timestamps[i] = row.timestamp().toString();
            speeds[i] = row.speed();
        }

        Integer inserted = jdbcTemplate.execute((Connection conn) -> {
            Array sensorArr = null;
            Array tsArr = null;
            Array speedArr = null;
            try {
                sensorArr = conn.createArrayOf("int8", sensorIds);
                tsArr = conn.createArrayOf("timestamptz", timestamps);
                speedArr = conn.createArrayOf("float8", speeds);

                try (PreparedStatement ps = conn.prepareStatement(UNNEST_INSERT_SQL)) {
                    ps.setLong(1, importJobId);
                    ps.setArray(2, sensorArr);
                    ps.setArray(3, tsArr);
                    ps.setArray(4, speedArr);
                    return ps.executeUpdate();
                }
            } finally {
                freeQuietly(sensorArr);
                freeQuietly(tsArr);
                freeQuietly(speedArr);
            }
        });

        return inserted != null ? inserted : 0;
    }

    private static void freeQuietly(Array array) {
        if (array != null) {
            try {
                array.free();
            } catch (SQLException ignored) {
                // Ignoré à la fermeture
            }
        }
    }
}
