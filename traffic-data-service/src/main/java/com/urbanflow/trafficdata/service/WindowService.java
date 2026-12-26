package com.urbanflow.trafficdata.service;

import com.urbanflow.trafficdata.config.DataProperties;
import com.urbanflow.trafficdata.dto.WindowResponse;
import com.urbanflow.trafficdata.entity.Observation;
import com.urbanflow.trafficdata.exception.BadRequestException;
import com.urbanflow.trafficdata.exception.ConflictException;
import com.urbanflow.trafficdata.exception.ResourceNotFoundException;
import com.urbanflow.trafficdata.repository.ObservationRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WindowService {

    private final ObservationRepository observationRepository;
    private final DataProperties dataProperties;

    public WindowService(
            ObservationRepository observationRepository,
            DataProperties dataProperties) {
        this.observationRepository = observationRepository;
        this.dataProperties = dataProperties;
    }

    @Transactional(readOnly = true)
    public WindowResponse getWindow(Integer requestedSize, String rawEnd) {
        int size = (requestedSize != null) ? requestedSize : dataProperties.getDefaultWindowSize();
        int maxSize = dataProperties.getMaxWindowSize();
        if (size < 1 || size > maxSize) {
            throw new BadRequestException(
                    "INVALID_WINDOW_SIZE",
                    "Le paramètre size doit être compris entre 1 et " + maxSize + "."
            );
        }

        Instant end;
        if (rawEnd != null && !rawEnd.isBlank()) {
            try {
                end = ObservationValidator.parseIsoTimestampToUtc(rawEnd.trim());
            } catch (DateTimeParseException ex) {
                throw new BadRequestException(
                        "VALIDATION_ERROR",
                        "Format ISO-8601 invalide pour le paramètre 'end' : " + rawEnd
                );
            }
        } else {
            end = observationRepository.findMaxTimestamp()
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "NO_OBSERVATIONS",
                            "Aucune observation n'est présente en base."
                    ));
        }

        Duration step = Duration.ofMinutes(dataProperties.getStepMinutes());
        Instant start = end.minus(step.multipliedBy(size - 1L));

        List<Instant> timestamps = new ArrayList<>(size);
        Map<Instant, Integer> timeIndexByInstant = new HashMap<>(size * 2);
        for (int t = 0; t < size; t++) {
            Instant ts = start.plus(step.multipliedBy(t));
            timestamps.add(ts);
            timeIndexByInstant.put(ts, t);
        }

        // Une seule requête SQL sur la période [start, end], puis assemblage en mémoire
        List<Observation> rows = observationRepository.findAllInPeriod(start, end);
        if (rows.isEmpty()) {
            if (observationRepository.findMaxTimestamp().isEmpty()) {
                throw new ResourceNotFoundException(
                        "NO_OBSERVATIONS",
                        "Aucune observation n'est présente en base."
                );
            }
            throw new ConflictException(
                    "WINDOW_INCOMPLETE",
                    "Aucune observation disponible sur la période [" + start + ", " + end + "]."
            );
        }

        TreeSet<Long> orderedSensorsSet = new TreeSet<>();
        for (Observation obs : rows) {
            orderedSensorsSet.add(obs.getSensorId());
        }
        List<Long> sensorIds = new ArrayList<>(orderedSensorsSet);
        int nSensors = sensorIds.size();

        Map<Long, Integer> sensorIndexById = new HashMap<>(nSensors * 2);
        for (int s = 0; s < nSensors; s++) {
            sensorIndexById.put(sensorIds.get(s), s);
        }

        double[][] values = new double[size][nSensors];
        for (int t = 0; t < size; t++) {
            Arrays.fill(values[t], Double.NaN);
        }

        int filledCount = 0;
        for (Observation obs : rows) {
            Integer tIdx = timeIndexByInstant.get(obs.getTimestamp());
            if (tIdx != null) {
                int sIdx = sensorIndexById.get(obs.getSensorId());
                if (Double.isNaN(values[tIdx][sIdx])) {
                    values[tIdx][sIdx] = obs.getSpeed();
                    filledCount++;
                }
            }
        }

        int expectedTotal = size * nSensors;
        if (filledCount != expectedTotal) {
            throw new ConflictException(
                    "WINDOW_INCOMPLETE",
                    "Fenêtre incomplète sur [" + start + ", " + end + "] : "
                            + filledCount + "/" + expectedTotal + " valeurs présentes."
            );
        }

        return new WindowResponse(size, timestamps, sensorIds, values);
    }
}
