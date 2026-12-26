package com.urbanflow.gateway.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.urbanflow.gateway.error.ErrorResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient(timeout = "20s")
@TestPropertySource(properties = {
        "JWT_SECRET=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
        "GATEWAY_ADMIN_USERNAME=admin",
        "GATEWAY_ADMIN_PASSWORD=admin123",
        "GATEWAY_ANALYST_USERNAME=analyste",
        "GATEWAY_ANALYST_PASSWORD=analyste123",
        "RATE_LIMIT_LOGIN_PER_MINUTE=0",
        "RATE_LIMIT_API_PER_MINUTE=0"
})
class AuthControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void loginAdminAndAnalystShouldReturn200WithExpectedRoles() {
        LoginResponse adminResp = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new LoginRequest("admin", "admin123"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(LoginResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(adminResp).isNotNull();
        assertThat(adminResp.role()).isEqualTo("ADMIN");
        assertThat(adminResp.tokenType()).isEqualTo("Bearer");
        assertThat(adminResp.expiresIn()).isEqualTo(3600L);
        assertThat(adminResp.accessToken()).isNotBlank();

        LoginResponse analystResp = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new LoginRequest("analyste", "analyste123"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(LoginResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(analystResp).isNotNull();
        assertThat(analystResp.role()).isEqualTo("ANALYSTE");
        assertThat(analystResp.tokenType()).isEqualTo("Bearer");
        assertThat(analystResp.accessToken()).isNotBlank();
    }

    @Test
    void wrongPasswordAndUnknownUserShouldReturn401WithIdenticalMessage() {
        ErrorResponse wrongPasswordErr = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new LoginRequest("admin", "wrong-pass"))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody(ErrorResponse.class)
                .returnResult()
                .getResponseBody();

        ErrorResponse unknownUserErr = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new LoginRequest("ghost-user", "wrong-pass"))
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody(ErrorResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(wrongPasswordErr).isNotNull();
        assertThat(unknownUserErr).isNotNull();
        assertThat(wrongPasswordErr.code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(unknownUserErr.code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(wrongPasswordErr.message()).isEqualTo(unknownUserErr.message());
        assertThat(wrongPasswordErr.traceId()).isNotBlank();
    }

    @Test
    void invalidLoginPayloadShouldReturn400ValidationError() {
        webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"username\":\"\",\"password\":\"\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.code").isEqualTo("VALIDATION_ERROR")
                .jsonPath("$.path").isEqualTo("/api/auth/login")
                .jsonPath("$.traceId").isNotEmpty();
    }

    @Test
    void meEndpointShouldReturnIdentityWithTokenAnd401WithoutToken() {
        webTestClient.get()
                .uri("/api/auth/me")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.code").isEqualTo("UNAUTHORIZED");

        LoginResponse login = webTestClient.post()
                .uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(new LoginRequest("analyste", "analyste123"))
                .exchange()
                .expectStatus().isOk()
                .expectBody(LoginResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(login).isNotNull();

        webTestClient.get()
                .uri("/api/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login.accessToken())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.username").isEqualTo("analyste")
                .jsonPath("$.role").isEqualTo("ANALYSTE");
    }
}
