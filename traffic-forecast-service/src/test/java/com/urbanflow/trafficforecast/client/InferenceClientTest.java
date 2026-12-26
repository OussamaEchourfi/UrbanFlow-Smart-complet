package com.urbanflow.trafficforecast.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServiceUnavailable;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanflow.trafficforecast.client.InferenceClient.InferencePredictResponse;
import com.urbanflow.trafficforecast.exception.InferenceBadRequestException;
import com.urbanflow.trafficforecast.exception.InferenceModelNotLoadedException;
import com.urbanflow.trafficforecast.exception.InferenceTimeoutException;
import com.urbanflow.trafficforecast.exception.InferenceUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class InferenceClientTest {

    private MockRestServiceServer server;
    private InferenceClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ai-inference:8000");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new InferenceClient(builder.build(), new ObjectMapper());
    }

    @Test
    void shouldMapSuccess200Response() {
        server.expect(requestTo("http://ai-inference:8000/predict"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {
                          "model": "LSTM",
                          "modelVersion": "L48-e82f56ba",
                          "horizonMinutes": [5, 10, 15],
                          "predictions": [[60.1], [60.2], [60.3]],
                          "latencyMs": 12.34
                        }
                        """, MediaType.APPLICATION_JSON));

        InferencePredictResponse res = client.predict("LSTM", new double[][]{{60.0}});

        assertEquals("L48-e82f56ba", res.modelVersion());
        assertEquals(12.34, res.latencyMs(), 1e-6);
        server.verify();
    }

    @Test
    void shouldMap422ToInferenceBadRequestException() {
        server.expect(requestTo("http://ai-inference:8000/predict"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"detail\":\"Invalid shape\"}"));

        assertThrows(
                InferenceBadRequestException.class,
                () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
        );
        server.verify();
    }

    @Test
    void shouldMap503ModelNotLoadedToInferenceModelNotLoadedException() {
        server.expect(requestTo("http://ai-inference:8000/predict"))
                .andRespond(withServiceUnavailable()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"detail\":{\"code\":\"MODEL_NOT_LOADED\",\"message\":\"Not loaded\"}}"));

        assertThrows(
                InferenceModelNotLoadedException.class,
                () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
        );
        server.verify();
    }

    @Test
    void shouldMapSocketReadTimeoutToInferenceTimeoutException() {
        server.expect(requestTo("http://ai-inference:8000/predict"))
                .andRespond(request -> {
                    throw new SocketTimeoutException("Read timed out");
                });

        assertThrows(
                InferenceTimeoutException.class,
                () -> client.predict("LSTM", new double[][]{{60.0}})
        );
        server.verify();
    }

    @Test
    void shouldMapConnectionRefusedAndGeneric5xxToInferenceUnavailableException() {
        server.expect(requestTo("http://ai-inference:8000/predict"))
                .andRespond(request -> {
                    throw new ConnectException("Connection refused");
                });

        assertThrows(
                InferenceUnavailableException.class,
                () -> client.predict("LSTM", new double[][]{{60.0}})
        );
        server.verify();
    }

    @Test
    void circuitBreakerShouldOpenAfterThreeConsecutiveFailuresAndIgnoreModelNotLoaded() throws Exception {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(5)
                .minimumNumberOfCalls(3)
                .failureRateThreshold(50.0f)
                .waitDurationInOpenState(Duration.ofMillis(80))
                .permittedNumberOfCallsInHalfOpenState(2)
                .automaticTransitionFromOpenToHalfOpenEnabled(false)
                .recordExceptions(InferenceTimeoutException.class, InferenceUnavailableException.class)
                .ignoreExceptions(InferenceModelNotLoadedException.class, InferenceBadRequestException.class)
                .build();

        CircuitBreaker cb = CircuitBreaker.of("inference-test", config);

        // ModelNotLoaded est ignorée : 3 appels en erreur n'ouvrent PAS le circuit
        for (int i = 0; i < 3; i++) {
            server.reset();
            server.expect(requestTo("http://ai-inference:8000/predict"))
                    .andRespond(withServiceUnavailable()
                            .contentType(MediaType.APPLICATION_JSON)
                            .body("{\"detail\":{\"code\":\"MODEL_NOT_LOADED\"}}"));
            Supplier<InferencePredictResponse> call = CircuitBreaker.decorateSupplier(
                    cb, () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
            );
            assertThrows(InferenceModelNotLoadedException.class, call::get);
        }
        assertEquals(CircuitBreaker.State.CLOSED, cb.getState());

        // 3 échecs consécutifs InferenceUnavailable -> ouverture du circuit
        for (int i = 0; i < 3; i++) {
            server.reset();
            server.expect(requestTo("http://ai-inference:8000/predict"))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
            Supplier<InferencePredictResponse> call = CircuitBreaker.decorateSupplier(
                    cb, () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
            );
            assertThrows(InferenceUnavailableException.class, call::get);
        }
        assertEquals(CircuitBreaker.State.OPEN, cb.getState());

        // L'appel suivant échoue immédiatement avec CallNotPermittedException
        Supplier<InferencePredictResponse> blockedCall = CircuitBreaker.decorateSupplier(
                cb, () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
        );
        assertThrows(CallNotPermittedException.class, blockedCall::get);

        // Après la durée réduite (80 ms), transition vers HALF_OPEN puis refermeture après 2 succès
        Thread.sleep(110);
        cb.transitionToHalfOpenState();
        for (int i = 0; i < 2; i++) {
            server.reset();
            server.expect(requestTo("http://ai-inference:8000/predict"))
                    .andRespond(withSuccess("""
                            {"model":"GCN_LSTM","modelVersion":"L48-x","horizonMinutes":[5,10,15],"predictions":[[60.0]],"latencyMs":5.0}
                            """, MediaType.APPLICATION_JSON));
            Supplier<InferencePredictResponse> recoveryCall = CircuitBreaker.decorateSupplier(
                    cb, () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
            );
            recoveryCall.get();
        }
        assertEquals(CircuitBreaker.State.CLOSED, cb.getState());
    }
}
