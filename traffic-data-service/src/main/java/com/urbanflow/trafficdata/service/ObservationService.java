package com.urbanflow.trafficdata.service;

import com.urbanflow.trafficdata.config.DataProperties;
import com.urbanflow.trafficdata.dto.ObservationResponse;
import com.urbanflow.trafficdata.dto.ObservationSummaryResponse;
import com.urbanflow.trafficdata.dto.PageResponse;
import com.urbanflow.trafficdata.entity.Observation;
import com.urbanflow.trafficdata.exception.BadRequestException;
import com.urbanflow.trafficdata.mapper.ObservationMapper;
import com.urbanflow.trafficdata.repository.ObservationRepository;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ObservationService {

    private static final int MAX_OBSERVATION_PAGE_SIZE = 5000;

    private final ObservationRepository observationRepository;
    private final ObservationMapper observationMapper;
    private final DataProperties dataProperties;

    public ObservationService(
            ObservationRepository observationRepository,
            ObservationMapper observationMapper,
            DataProperties dataProperties) {
        this.observationRepository = observationRepository;
        this.observationMapper = observationMapper;
        this.dataProperties = dataProperties;
    }

    @Transactional(readOnly = true)
    public PageResponse<ObservationResponse> getObservationsBySensor(
            Long sensorId,
            String rawFrom,
            String rawTo,
            int page,
            int size) {
        if (sensorId == null || sensorId <= 0) {
            throw new BadRequestException("VALIDATION_ERROR", "L'identifiant sensorId doit être strictement positif.");
        }
        if (page < 0) {
            throw new BadRequestException("VALIDATION_ERROR", "Le paramètre page doit être >= 0.");
        }
        if (size < 1 || size > MAX_OBSERVATION_PAGE_SIZE) {
            throw new BadRequestException(
                    "VALIDATION_ERROR",
                    "Le paramètre size doit être compris entre 1 et " + MAX_OBSERVATION_PAGE_SIZE + "."
            );
        }

        Instant from = parseOptionalInstant(rawFrom, "from");
        Instant to = parseOptionalInstant(rawTo, "to");
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException(
                    "INVALID_DATE_RANGE",
                    "Le paramètre 'from' doit être antérieur ou égal à 'to'."
            );
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "timestamp"));
        Page<Observation> obsPage;
        if (from != null && to != null) {
            obsPage = observationRepository.findBySensorIdAndTimestampBetween(sensorId, from, to, pageable);
        } else if (from != null) {
            obsPage = observationRepository.findBySensorIdAndTimestampGreaterThanEqual(sensorId, from, pageable);
        } else if (to != null) {
            obsPage = observationRepository.findBySensorIdAndTimestampLessThanEqual(sensorId, to, pageable);
        } else {
            obsPage = observationRepository.findBySensorId(sensorId, pageable);
        }

        List<ObservationResponse> content = obsPage.getContent().stream()
                .map(observationMapper::toResponse)
                .toList();

        return new PageResponse<>(content, obsPage.getNumber(), obsPage.getSize(), obsPage.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ObservationSummaryResponse getSummary() {
        List<Object[]> rows = observationRepository.computeSummaryAggregates();
        if (rows == null || rows.isEmpty()) {
            return new ObservationSummaryResponse(null, null, 0L, 0L, dataProperties.getStepMinutes());
        }
        Object[] agg = rows.get(0);
        long obsCount = agg[3] instanceof Number n ? n.longValue() : 0L;
        if (obsCount == 0L) {
            return new ObservationSummaryResponse(null, null, 0L, 0L, dataProperties.getStepMinutes());
        }
        Instant minTs = (Instant) agg[0];
        Instant maxTs = (Instant) agg[1];
        long sensorCount = agg[2] instanceof Number n ? n.longValue() : 0L;
        return new ObservationSummaryResponse(
                minTs,
                maxTs,
                sensorCount,
                obsCount,
                dataProperties.getStepMinutes()
        );
    }

    private static Instant parseOptionalInstant(String raw, String paramName) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ObservationValidator.parseIsoTimestampToUtc(raw.trim());
        } catch (DateTimeParseException ex) {
            throw new BadRequestException(
                    "VALIDATION_ERROR",
                    "Format ISO-8601 invalide pour le paramètre '" + paramName + "' : " + raw
            );
        }
    }
}
