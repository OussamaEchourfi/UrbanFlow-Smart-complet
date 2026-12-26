package com.urbanflow.trafficdata.service;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.urbanflow.trafficdata.entity.FileFormat;
import com.urbanflow.trafficdata.exception.BadRequestException;
import com.urbanflow.trafficdata.service.ObservationValidator.RawObservationRow;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;

@Component
public class ObservationFileParser {

    private static final String COL_SENSOR_ID = "sensorid";
    private static final String COL_TIMESTAMP = "timestamp";
    private static final String COL_SPEED = "speed";

    private final JsonFactory jsonFactory = new JsonFactory();

    /**
     * Lit le flux en streaming sans charger l'intégralité du fichier en mémoire.
     * Le callback {@code onHeaderValidated} est exécuté dès que la structure initiale
     * (en-tête CSV ou début de tableau JSON) est validée, avant la lecture des lignes.
     */
    public void parseStream(
            InputStream inputStream,
            FileFormat format,
            Runnable onHeaderValidated,
            Consumer<RawObservationRow> rowConsumer) throws IOException {
        if (format == FileFormat.CSV) {
            parseCsv(inputStream, onHeaderValidated, rowConsumer);
        } else if (format == FileFormat.JSON) {
            parseJson(inputStream, onHeaderValidated, rowConsumer);
        } else {
            throw new BadRequestException("INVALID_FORMAT", "Format non supporté : " + format);
        }
    }

    private void parseCsv(
            InputStream inputStream,
            Runnable onHeaderValidated,
            Consumer<RawObservationRow> rowConsumer) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
             CSVParser csvParser = CSVFormat.DEFAULT.parse(reader)) {

            Iterator<CSVRecord> iterator = csvParser.iterator();
            if (!iterator.hasNext()) {
                throw new BadRequestException("EMPTY_FILE", "Le fichier CSV est vide.");
            }

            CSVRecord headerRecord = iterator.next();
            Map<String, Integer> headerIndex = new HashMap<>();
            for (int i = 0; i < headerRecord.size(); i++) {
                String normalized = normalizeColumnName(headerRecord.get(i));
                if (!normalized.isEmpty()) {
                    headerIndex.putIfAbsent(normalized, i);
                }
            }

            List<String> missing = new ArrayList<>();
            if (!headerIndex.containsKey(COL_SENSOR_ID)) {
                missing.add("sensorId");
            }
            if (!headerIndex.containsKey(COL_TIMESTAMP)) {
                missing.add("timestamp");
            }
            if (!headerIndex.containsKey(COL_SPEED)) {
                missing.add("speed");
            }
            if (!missing.isEmpty()) {
                throw new BadRequestException(
                        "MISSING_COLUMNS",
                        "Colonnes obligatoires manquantes dans l'en-tête CSV : " + String.join(", ", missing)
                );
            }

            if (!iterator.hasNext()) {
                throw new BadRequestException("EMPTY_FILE", "Le fichier CSV ne contient aucune ligne de données.");
            }

            int sensorCol = headerIndex.get(COL_SENSOR_ID);
            int tsCol = headerIndex.get(COL_TIMESTAMP);
            int speedCol = headerIndex.get(COL_SPEED);

            if (onHeaderValidated != null) {
                onHeaderValidated.run();
            }

            while (iterator.hasNext()) {
                CSVRecord rec = iterator.next();
                int lineNumber = (int) rec.getRecordNumber();
                String rawSensor = sensorCol < rec.size() ? rec.get(sensorCol) : null;
                String rawTs = tsCol < rec.size() ? rec.get(tsCol) : null;
                String rawSpeed = speedCol < rec.size() ? rec.get(speedCol) : null;
                rowConsumer.accept(new RawObservationRow(lineNumber, rawSensor, rawTs, rawSpeed));
            }
        } catch (IllegalStateException | IllegalArgumentException ex) {
            throw new BadRequestException("INVALID_CSV", "Fichier CSV mal formé : " + ex.getMessage());
        }
    }

    private void parseJson(
            InputStream inputStream,
            Runnable onHeaderValidated,
            Consumer<RawObservationRow> rowConsumer) throws IOException {
        try (JsonParser jp = jsonFactory.createParser(inputStream)) {
            JsonToken first = jp.nextToken();
            if (first == null) {
                throw new BadRequestException("EMPTY_FILE", "Le fichier JSON est vide.");
            }
            if (first != JsonToken.START_ARRAY) {
                throw new BadRequestException("INVALID_JSON", "Un tableau JSON d'objets est attendu.");
            }

            JsonToken token = jp.nextToken();
            if (token == JsonToken.END_ARRAY) {
                throw new BadRequestException("EMPTY_FILE", "Le tableau JSON ne contient aucune observation.");
            }

            boolean headerCallbackCalled = false;
            int itemIndex = 0;

            while (token != null && token != JsonToken.END_ARRAY) {
                if (token != JsonToken.START_OBJECT) {
                    throw new BadRequestException("INVALID_JSON", "Chaque élément du tableau JSON doit être un objet.");
                }

                itemIndex++;
                int lineNumber = Math.max(jp.currentLocation().getLineNr(), itemIndex);
                boolean hasSensorKey = false;
                boolean hasTimestampKey = false;
                boolean hasSpeedKey = false;
                String rawSensor = null;
                String rawTs = null;
                String rawSpeed = null;

                while (jp.nextToken() != JsonToken.END_OBJECT) {
                    String fieldName = normalizeColumnName(jp.currentName());
                    JsonToken valToken = jp.nextToken();
                    if (valToken == JsonToken.START_OBJECT || valToken == JsonToken.START_ARRAY) {
                        jp.skipChildren();
                        continue;
                    }
                    String valStr = (valToken == JsonToken.VALUE_NULL) ? null : jp.getValueAsString();
                    switch (fieldName) {
                        case COL_SENSOR_ID -> {
                            hasSensorKey = true;
                            rawSensor = valStr;
                        }
                        case COL_TIMESTAMP -> {
                            hasTimestampKey = true;
                            rawTs = valStr;
                        }
                        case COL_SPEED -> {
                            hasSpeedKey = true;
                            rawSpeed = valStr;
                        }
                        default -> {
                            // Champ inconnu ignoré
                        }
                    }
                }

                if (itemIndex == 1 && (!hasSensorKey || !hasTimestampKey || !hasSpeedKey)) {
                    List<String> missing = new ArrayList<>();
                    if (!hasSensorKey) {
                        missing.add("sensorId");
                    }
                    if (!hasTimestampKey) {
                        missing.add("timestamp");
                    }
                    if (!hasSpeedKey) {
                        missing.add("speed");
                    }
                    throw new BadRequestException(
                            "MISSING_COLUMNS",
                            "Champs obligatoires manquants dans les objets JSON : " + String.join(", ", missing)
                    );
                }

                if (!headerCallbackCalled) {
                    if (onHeaderValidated != null) {
                        onHeaderValidated.run();
                    }
                    headerCallbackCalled = true;
                }

                rowConsumer.accept(new RawObservationRow(lineNumber, rawSensor, rawTs, rawSpeed));
                token = jp.nextToken();
            }
        } catch (JsonParseException ex) {
            throw new BadRequestException("INVALID_JSON", "Syntaxe JSON invalide : " + ex.getMessage());
        }
    }

    private static String normalizeColumnName(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\uFEFF", "").replace(" ", "").trim().toLowerCase(Locale.ROOT);
    }
}
