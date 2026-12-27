package com.urbanflow.trafficforecast.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanflow.trafficforecast.exception.InferenceBadRequestException;
import com.urbanflow.trafficforecast.exception.InferenceModelNotLoadedException;
import com.urbanflow.trafficforecast.exception.InferenceTimeoutException;
import com.urbanflow.trafficforecast.exception.InferenceUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class InferenceClient {

    public record InferencePredictRequest(String model, double[][] window) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InferencePredictResponse(
            String model,
            String modelVersion,
            List<Integer> horizonMinutes,
            double[][] predictions,
            double latencyMs
    ) {
    }

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public InferenceClient(
            @Qualifier("aiInferenceRestClient") RestClient restClient,
            ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Retry(name = "inference")
    @CircuitBreaker(name = "inference")
    public InferencePredictResponse predict(String model, double[][] window) {
        try {
            InferencePredictResponse response = restClient.post()
                    .uri("/predict")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new InferencePredictRequest(model, window))
                    .retrieve()
                    .body(InferencePredictResponse.class);

            if (response == null || response.predictions() == null || response.modelVersion() == null) {
                throw new InferenceUnavailableException("Réponse vide ou incomplète reçue depuis ai-inference.");
            }
            return response;
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == 422) {
                throw new InferenceBadRequestException(
                        "Validation 422 rejetée par ai-inference : " + ex.getResponseBodyAsString(),
                        ex
                );
            }
            throw new InferenceUnavailableException(
                    "Erreur HTTP cliente inattendue depuis ai-inference (" + ex.getStatusCode().value() + ").",
                    ex
            );
        } catch (HttpServerErrorException ex) {
            if (ex.getStatusCode().value() == 503 && isModelNotLoadedResponse(ex.getResponseBodyAsString())) {
                throw new InferenceModelNotLoadedException(
                        "Le modèle '" + model + "' n'est pas chargé dans ai-inference.",
                        ex
                );
            }
            throw new InferenceUnavailableException(
                    "Erreur serveur ai-inference (" + ex.getStatusCode().value() + ").",
                    ex
            );
        } catch (ResourceAccessException ex) {
            if (isReadTimeout(ex)) {
                throw new InferenceTimeoutException(
                        "Délai de lecture dépassé lors de l'appel à ai-inference.",
                        ex
                );
            }
            throw new InferenceUnavailableException(
                    "Impossible de joindre ai-inference : " + ex.getMessage(),
                    ex
            );
        } catch (InferenceUnavailableException ex) {
            throw ex;
        } catch (RestClientException ex) {
            if (isReadTimeout(ex)) {
                throw new InferenceTimeoutException(
                        "Délai de lecture dépassé lors de l'appel à ai-inference.",
                        ex
                );
            }
            throw new InferenceUnavailableException(
                    "Réponse illisible ou erreur de communication avec ai-inference : " + ex.getMessage(),
                    ex
            );
        }
    }

    private boolean isModelNotLoadedResponse(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return false;
        }
        try {
            JsonNode root = objectMapper.readTree(rawBody);
            String detailCode = root.path("detail").path("code").asText("");
            String topCode = root.path("code").asText("");
            return "MODEL_NOT_LOADED".equals(detailCode) || "MODEL_NOT_LOADED".equals(topCode);
        } catch (Exception ignored) {
            return rawBody.contains("MODEL_NOT_LOADED");
        }
    }

    private static boolean isReadTimeout(Throwable throwable) {
        Throwable cur = throwable;
        int depth = 0;
        while (cur != null && depth++ < 20) {
            if (cur instanceof HttpTimeoutException) {
                return true;
            }
            if (cur instanceof SocketTimeoutException ste) {
                String msg = ste.getMessage();
                if (msg != null && msg.toLowerCase(Locale.ROOT).contains("connect timed out")) {
                    return false;
                }
                return true;
            }
            if (cur instanceof InterruptedIOException iioe) {
                String msg = iioe.getMessage();
                if (msg != null && msg.toLowerCase(Locale.ROOT).contains("timed out")
                        && !msg.toLowerCase(Locale.ROOT).contains("connect")) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }
}
