package com.urbanflow.trafficforecast.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.exception.ResourceNotFoundException;
import com.urbanflow.trafficforecast.exception.ServiceUnavailableException;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class TrafficDataClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SummaryDto(
            Instant minTimestamp,
            Instant maxTimestamp,
            long sensorCount,
            long observationCount,
            int stepMinutes
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WindowDto(
            int size,
            List<Instant> timestamps,
            List<Long> sensorIds,
            double[][] values
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ObservationItemDto(
            Long sensorId,
            Instant timestamp,
            double speed
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ObservationPageDto(
            List<ObservationItemDto> content,
            int page,
            int size,
            long totalElements
    ) {
    }

    private final RestClient restClient;

    public TrafficDataClient(@Qualifier("trafficDataRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public SummaryDto getSummary() {
        try {
            return restClient.get()
                    .uri("/api/observations/summary")
                    .retrieve()
                    .body(SummaryDto.class);
        } catch (RestClientException ex) {
            throw new ServiceUnavailableException(
                    "TRAFFIC_DATA_UNAVAILABLE",
                    "Impossible de joindre traffic-data-service (/summary) : " + ex.getMessage(),
                    ex
            );
        }
    }

    public WindowDto getWindow(int size, Instant end) {
        try {
            return restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/observations/window")
                            .queryParam("size", size)
                            .queryParam("end", end.toString())
                            .build())
                    .retrieve()
                    .body(WindowDto.class);
        } catch (HttpClientErrorException.NotFound ex) {
            throw new ResourceNotFoundException(
                    "NO_OBSERVATIONS",
                    "Aucune observation disponible dans traffic-data-service."
            );
        } catch (HttpClientErrorException.Conflict ex) {
            throw new ConflictException(
                    "WINDOW_INCOMPLETE",
                    "Fenêtre d'observations incomplète pour referenceTime=" + end
            );
        } catch (HttpClientErrorException ex) {
            int code = ex.getStatusCode().value();
            if (code == 404) {
                throw new ResourceNotFoundException(
                        "NO_OBSERVATIONS",
                        "Aucune observation disponible dans traffic-data-service."
                );
            }
            if (code == 409) {
                throw new ConflictException(
                        "WINDOW_INCOMPLETE",
                        "Fenêtre d'observations incomplète pour referenceTime=" + end
                );
            }
            throw new ServiceUnavailableException(
                    "TRAFFIC_DATA_UNAVAILABLE",
                    "Réponse inattendue de traffic-data-service (" + code + ").",
                    ex
            );
        } catch (RestClientException ex) {
            throw new ServiceUnavailableException(
                    "TRAFFIC_DATA_UNAVAILABLE",
                    "Impossible de joindre traffic-data-service (/window) : " + ex.getMessage(),
                    ex
            );
        }
    }

    public List<ObservationItemDto> getObservations(long sensorId, Instant from, Instant to, int size) {
        try {
            ObservationPageDto page = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/observations/{sensorId}")
                            .queryParam("from", from.toString())
                            .queryParam("to", to.toString())
                            .queryParam("size", size)
                            .build(sensorId))
                    .retrieve()
                    .body(ObservationPageDto.class);
            return (page != null && page.content() != null) ? page.content() : List.of();
        } catch (RestClientException ex) {
            throw new ServiceUnavailableException(
                    "TRAFFIC_DATA_UNAVAILABLE",
                    "Impossible de joindre traffic-data-service (/observations) : " + ex.getMessage(),
                    ex
            );
        }
    }
}
