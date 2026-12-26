package com.urbanflow.trafficdata.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.urbanflow.trafficdata.config.RoadNetworkProperties;
import com.urbanflow.trafficdata.config.TraceIdFilter;
import com.urbanflow.trafficdata.exception.ServiceUnavailableException;
import java.time.Duration;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RoadNetworkClient {

    public enum SensorStatus {
        ACTIVE,
        INACTIVE,
        NOT_FOUND
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RemoteSensorDto(Long id, Integer externalId, boolean active) {
    }

    private final RestClient restClient;

    @Autowired
    public RoadNetworkClient(RoadNetworkProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(properties.getReadTimeoutMs()));
        this.restClient = RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(factory)
                .build();
    }

    public RoadNetworkClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public SensorStatus checkSensor(long sensorId) {
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/sensors/{id}", sensorId);

            String traceId = MDC.get(TraceIdFilter.MDC_TRACE_ID_KEY);
            if (traceId != null && !traceId.isBlank()) {
                spec = spec.header(TraceIdFilter.TRACE_ID_HEADER, traceId);
            }

            RemoteSensorDto dto = spec.retrieve().body(RemoteSensorDto.class);
            if (dto == null) {
                return SensorStatus.NOT_FOUND;
            }
            return dto.active() ? SensorStatus.ACTIVE : SensorStatus.INACTIVE;
        } catch (HttpClientErrorException.NotFound ex) {
            return SensorStatus.NOT_FOUND;
        } catch (HttpClientErrorException ex) {
            HttpStatusCode code = ex.getStatusCode();
            if (code.value() == 404) {
                return SensorStatus.NOT_FOUND;
            }
            throw new ServiceUnavailableException(
                    "ROAD_NETWORK_UNAVAILABLE",
                    "Réponse inattendue de road-network-service (" + code.value() + ").",
                    ex
            );
        } catch (RestClientException ex) {
            throw new ServiceUnavailableException(
                    "ROAD_NETWORK_UNAVAILABLE",
                    "Impossible de joindre road-network-service pour vérifier le capteur id=" + sensorId + ".",
                    ex
            );
        }
    }
}
