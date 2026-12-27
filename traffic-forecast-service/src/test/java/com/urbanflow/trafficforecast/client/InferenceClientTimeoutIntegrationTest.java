package com.urbanflow.trafficforecast.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanflow.trafficforecast.config.ResilienceConfig;
import com.urbanflow.trafficforecast.exception.InferenceBadRequestException;
import com.urbanflow.trafficforecast.exception.InferenceModelNotLoadedException;
import com.urbanflow.trafficforecast.exception.InferenceTimeoutException;
import com.urbanflow.trafficforecast.exception.InferenceUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class InferenceClientTimeoutIntegrationTest {

    private static InferenceClient buildRealClient(String baseUrl, int connectMs, int readMs) {
        ResilienceConfig.EndpointConfig cfg = new ResilienceConfig.EndpointConfig();
        cfg.setBaseUrl(baseUrl);
        cfg.setConnectTimeoutMs(connectMs);
        cfg.setReadTimeoutMs(readMs);
        RestClient restClient = ResilienceConfig.buildRestClient(cfg);
        return new InferenceClient(restClient, new ObjectMapper());
    }

    private static Retry buildInferenceRetry() {
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(50))
                .retryExceptions(InferenceUnavailableException.class)
                .ignoreExceptions(
                        InferenceTimeoutException.class,
                        CallNotPermittedException.class,
                        InferenceModelNotLoadedException.class,
                        InferenceBadRequestException.class
                )
                .build();
        return Retry.of("inference-test", config);
    }

    @Test
    void delayedResponseBeyondReadTimeoutShouldThrowInferenceTimeoutExceptionAndNotRetry() throws IOException {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse()
                    .setSocketPolicy(SocketPolicy.NO_RESPONSE)
                    .setHeadersDelay(2500, TimeUnit.MILLISECONDS));
            server.enqueue(new MockResponse().setResponseCode(200));
            server.start();

            String baseUrl = server.url("/").toString().replaceAll("/$", "");
            InferenceClient client = buildRealClient(baseUrl, 2000, 1000);
            Retry retry = buildInferenceRetry();

            Supplier<InferenceClient.InferencePredictResponse> call = Retry.decorateSupplier(
                    retry, () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
            );

            assertThrows(InferenceTimeoutException.class, call::get);
            assertEquals(1, server.getRequestCount(), "Un timeout ne doit déclencher aucune nouvelle tentative");
        }
    }

    @Test
    void server503UnavailableShouldRetryOnceAndSendTwoRequests() throws IOException {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(503).setBody("{\"detail\":\"overloaded\"}"));
            server.enqueue(new MockResponse().setResponseCode(503).setBody("{\"detail\":\"overloaded\"}"));
            server.start();

            String baseUrl = server.url("/").toString().replaceAll("/$", "");
            InferenceClient client = buildRealClient(baseUrl, 1000, 1000);
            Retry retry = buildInferenceRetry();

            Supplier<InferenceClient.InferencePredictResponse> call = Retry.decorateSupplier(
                    retry, () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
            );

            assertThrows(InferenceUnavailableException.class, call::get);
            assertEquals(2, server.getRequestCount(), "Une indisponibilité 503 doit déclencher 1 nouvelle tentative (2 requêtes)");
        }
    }

    @Test
    void connectionRefusedShouldThrowInferenceUnavailableException() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        InferenceClient client = buildRealClient("http://127.0.0.1:" + closedPort, 1000, 1000);
        assertThrows(
                InferenceUnavailableException.class,
                () -> client.predict("GCN_LSTM", new double[][]{{60.0}})
        );
    }
}
