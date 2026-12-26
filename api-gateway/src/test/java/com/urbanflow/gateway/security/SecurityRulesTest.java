package com.urbanflow.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.urbanflow.gateway.auth.JwtService;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient(timeout = "20s")
class SecurityRulesTest {

    private static final String DOWNSTREAM_409_JSON =
            "{\"timestamp\":\"2026-12-26T12:00:00Z\",\"status\":409,"
                    + "\"code\":\"SENSOR_ALREADY_EXISTS\",\"message\":\"Capteur externalId=9 existe déjà\","
                    + "\"path\":\"/api/sensors\",\"traceId\":\"trace-409\"}";

    private static MockWebServer roadNetworkServer;
    private static MockWebServer trafficDataServer;
    private static MockWebServer trafficForecastServer;

    private static final ConcurrentHashMap<String, RecordedRequest> requestsByTraceId = new ConcurrentHashMap<>();

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private JwtService jwtService;

    @BeforeAll
    static void startMockServers() throws IOException {
        Dispatcher defaultDispatcher = new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String traceId = request.getHeader("X-Trace-Id");
                if (traceId != null) {
                    requestsByTraceId.put(traceId, request);
                }
                if ("trace-409".equals(traceId)) {
                    return new MockResponse()
                            .setResponseCode(409)
                            .addHeader("Content-Type", "application/json")
                            .setBody(DOWNSTREAM_409_JSON);
                }
                int code = "POST".equalsIgnoreCase(request.getMethod()) ? 201 : 200;
                return new MockResponse()
                        .setResponseCode(code)
                        .addHeader("Content-Type", "application/json")
                        .setBody("{\"ok\":true,\"path\":\"" + request.getPath() + "\"}");
            }
        };

        roadNetworkServer = new MockWebServer();
        roadNetworkServer.setDispatcher(defaultDispatcher);
        roadNetworkServer.start();

        trafficDataServer = new MockWebServer();
        trafficDataServer.setDispatcher(defaultDispatcher);
        trafficDataServer.start();

        trafficForecastServer = new MockWebServer();
        trafficForecastServer.setDispatcher(defaultDispatcher);
        trafficForecastServer.start();
    }

    @AfterAll
    static void stopMockServers() throws IOException {
        if (roadNetworkServer != null) {
            roadNetworkServer.shutdown();
        }
        if (trafficDataServer != null) {
            trafficDataServer.shutdown();
        }
        if (trafficForecastServer != null) {
            trafficForecastServer.shutdown();
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("JWT_SECRET", () -> "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        registry.add("GATEWAY_ADMIN_USERNAME", () -> "admin");
        registry.add("GATEWAY_ADMIN_PASSWORD", () -> "admin123");
        registry.add("GATEWAY_ANALYST_USERNAME", () -> "analyste");
        registry.add("GATEWAY_ANALYST_PASSWORD", () -> "analyste123");
        registry.add("RATE_LIMIT_API_PER_MINUTE", () -> "0");
        registry.add("RATE_LIMIT_LOGIN_PER_MINUTE", () -> "0");
        registry.add("ROAD_NETWORK_URL", () -> roadNetworkServer.url("/").toString().replaceAll("/$", ""));
        registry.add("TRAFFIC_DATA_URL", () -> trafficDataServer.url("/").toString().replaceAll("/$", ""));
        registry.add("TRAFFIC_FORECAST_URL", () -> trafficForecastServer.url("/").toString().replaceAll("/$", ""));
    }

    @BeforeEach
    void clearCaptured() {
        requestsByTraceId.clear();
    }

    private String adminToken() {
        return jwtService.issueToken("admin", "ADMIN").token();
    }

    private String analystToken() {
        return jwtService.issueToken("analyste", "ANALYSTE").token();
    }

    @Test
    void unauthenticatedRequestsShouldReturn401ExceptLoginAndHealth() {
        webTestClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP");

        String[] protectedGetPaths = {
                "/api/sensors",
                "/api/edges",
                "/api/graph",
                "/api/data/imports",
                "/api/observations/summary",
                "/api/predictions",
                "/api/auth/me"
        };
        for (String path : protectedGetPaths) {
            webTestClient.get().uri(path)
                    .exchange()
                    .expectStatus().isUnauthorized()
                    .expectBody()
                    .jsonPath("$.status").isEqualTo(401)
                    .jsonPath("$.code").isEqualTo("UNAUTHORIZED")
                    .jsonPath("$.message").isNotEmpty()
                    .jsonPath("$.path").isEqualTo(path)
                    .jsonPath("$.traceId").isNotEmpty();
        }

        webTestClient.post().uri("/api/predictions")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"sensorId\":1}")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.code").isEqualTo("UNAUTHORIZED");
    }

    @Test
    void analystRoleMatrixShouldEnforceReadAndPredictionsOnly() {
        String token = analystToken();

        webTestClient.get().uri("/api/sensors")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isOk();

        webTestClient.post().uri("/api/sensors")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"externalId\":99}")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.status").isEqualTo(403)
                .jsonPath("$.code").isEqualTo("FORBIDDEN")
                .jsonPath("$.path").isEqualTo("/api/sensors")
                .jsonPath("$.traceId").isNotEmpty();

        webTestClient.get().uri("/api/data/imports")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.code").isEqualTo("FORBIDDEN");

        webTestClient.post().uri("/api/data/import")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.code").isEqualTo("FORBIDDEN");

        webTestClient.post().uri("/api/predictions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"sensorId\":1,\"modelType\":\"GCN_LSTM\"}")
                .exchange()
                .expectStatus().isCreated();
    }

    @Test
    void adminRoleShouldBeAllowedOnAllProtectedRoutes() {
        String token = adminToken();

        webTestClient.get().uri("/api/sensors")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isOk();

        webTestClient.post().uri("/api/sensors")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"externalId\":99}")
                .exchange()
                .expectStatus().isCreated();

        webTestClient.post().uri("/api/graph/import")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isCreated();

        webTestClient.get().uri("/api/data/imports")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isOk();

        webTestClient.post().uri("/api/data/import")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isCreated();

        webTestClient.post().uri("/api/predictions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"sensorId\":1}")
                .exchange()
                .expectStatus().isCreated();
    }

    @Test
    void authenticatedUnknownRouteShouldReturn404RouteNotFound() {
        webTestClient.get().uri("/api/inconnu")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + analystToken())
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.status").isEqualTo(404)
                .jsonPath("$.code").isEqualTo("ROUTE_NOT_FOUND")
                .jsonPath("$.path").isEqualTo("/api/inconnu")
                .jsonPath("$.traceId").isNotEmpty();
    }

    @Test
    void shouldSanitizeForgedIdentityHeadersStripAuthorizationAndPropagateTraceId() {
        String token = analystToken();

        // 1. Avec X-Trace-Id fourni par le client + en-têtes d'identité forgés
        webTestClient.post().uri("/api/predictions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("X-Auth-User", "hacker")
                .header("X-Auth-Role", "ADMIN")
                .header("X-Trace-Id", "client-trace-789")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"sensorId\":1}")
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().valueEquals("X-Trace-Id", "client-trace-789");

        RecordedRequest downstream1 = requestsByTraceId.get("client-trace-789");
        assertThat(downstream1).isNotNull();
        assertThat(downstream1.getHeader("X-Auth-User")).isEqualTo("analyste");
        assertThat(downstream1.getHeader("X-Auth-Role")).isEqualTo("ANALYSTE");
        assertThat(downstream1.getHeader("Authorization")).isNull();
        assertThat(downstream1.getHeader("X-Trace-Id")).isEqualTo("client-trace-789");

        // 2. Sans X-Trace-Id fourni -> génère un UUID, le transmet et le renvoie
        EntityExchangeResult<byte[]> res2 = webTestClient.get().uri("/api/sensors")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .returnResult();

        String generatedTraceId = res2.getResponseHeaders().getFirst("X-Trace-Id");
        assertThat(generatedTraceId).isNotBlank();
        assertThat(UUID.fromString(generatedTraceId)).isNotNull();

        RecordedRequest downstream2 = requestsByTraceId.get(generatedTraceId);
        assertThat(downstream2).isNotNull();
        assertThat(downstream2.getHeader("X-Trace-Id")).isEqualTo(generatedTraceId);
    }

    @Test
    void downstream409ShouldBeForwardedUnchanged() {
        webTestClient.post().uri("/api/sensors")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                .header("X-Trace-Id", "trace-409")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"externalId\":9}")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.CONFLICT)
                .expectBody(String.class)
                .isEqualTo(DOWNSTREAM_409_JSON);
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @AutoConfigureWebTestClient(timeout = "20s")
    class StoppedDownstreamTest {

        private static int closedPort;

        @Autowired
        private WebTestClient nestedClient;

        @Autowired
        private JwtService nestedJwtService;

        @BeforeAll
        static void findClosedPort() throws IOException {
            try (ServerSocket socket = new ServerSocket(0)) {
                closedPort = socket.getLocalPort();
            }
        }

        @DynamicPropertySource
        static void registerClosedDownstream(DynamicPropertyRegistry registry) {
            registry.add("JWT_SECRET", () -> "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
            registry.add("GATEWAY_ADMIN_USERNAME", () -> "admin");
            registry.add("GATEWAY_ADMIN_PASSWORD", () -> "admin123");
            registry.add("GATEWAY_ANALYST_USERNAME", () -> "analyste");
            registry.add("GATEWAY_ANALYST_PASSWORD", () -> "analyste123");
            registry.add("RATE_LIMIT_API_PER_MINUTE", () -> "0");
            registry.add("RATE_LIMIT_LOGIN_PER_MINUTE", () -> "0");
            registry.add("TRAFFIC_FORECAST_URL", () -> "http://127.0.0.1:" + closedPort);
        }

        @Test
        void stoppedDownstreamShouldReturn503ServiceUnavailableInErrorResponseFormat() {
            String token = nestedJwtService.issueToken("analyste", "ANALYSTE").token();

            nestedClient.post().uri("/api/predictions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .header("X-Trace-Id", "trace-503-test")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue("{\"sensorId\":1}")
                    .exchange()
                    .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                    .expectHeader().valueEquals("X-Trace-Id", "trace-503-test")
                    .expectBody()
                    .jsonPath("$.status").isEqualTo(503)
                    .jsonPath("$.code").isEqualTo("SERVICE_UNAVAILABLE")
                    .jsonPath("$.message").isNotEmpty()
                    .jsonPath("$.path").isEqualTo("/api/predictions")
                    .jsonPath("$.traceId").isEqualTo("trace-503-test");
        }
    }
}
