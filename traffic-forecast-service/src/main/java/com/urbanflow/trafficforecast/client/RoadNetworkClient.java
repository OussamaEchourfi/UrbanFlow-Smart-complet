package com.urbanflow.trafficforecast.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.exception.ResourceNotFoundException;
import com.urbanflow.trafficforecast.exception.ServiceUnavailableException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RoadNetworkClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SensorDto(Long id, Integer externalId, String name, boolean active) {
    }

    private final RestClient restClient;

    public RoadNetworkClient(@Qualifier("roadNetworkRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public SensorDto verifyActiveSensor(long sensorId) {
        try {
            SensorDto sensor = restClient.get()
                    .uri("/api/sensors/{id}", sensorId)
                    .retrieve()
                    .body(SensorDto.class);
            if (sensor == null) {
                throw new ResourceNotFoundException(
                        "SENSOR_NOT_FOUND",
                        "Capteur introuvable dans road-network-service : id=" + sensorId
                );
            }
            if (!sensor.active()) {
                throw new ConflictException(
                        "SENSOR_INACTIVE",
                        "Le capteur id=" + sensorId + " est inactif."
                );
            }
            return sensor;
        } catch (HttpClientErrorException.NotFound ex) {
            throw new ResourceNotFoundException(
                    "SENSOR_NOT_FOUND",
                    "Capteur introuvable dans road-network-service : id=" + sensorId
            );
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == 404) {
                throw new ResourceNotFoundException(
                        "SENSOR_NOT_FOUND",
                        "Capteur introuvable dans road-network-service : id=" + sensorId
                );
            }
            throw new ServiceUnavailableException(
                    "ROAD_NETWORK_UNAVAILABLE",
                    "Réponse inattendue de road-network-service (" + ex.getStatusCode().value() + ").",
                    ex
            );
        } catch (RestClientException ex) {
            throw new ServiceUnavailableException(
                    "ROAD_NETWORK_UNAVAILABLE",
                    "Impossible de joindre road-network-service : " + ex.getMessage(),
                    ex
            );
        }
    }
}
