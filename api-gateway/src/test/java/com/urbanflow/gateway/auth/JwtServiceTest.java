package com.urbanflow.gateway.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.urbanflow.gateway.config.GatewayProperties;
import com.urbanflow.gateway.security.SecurityConfig;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.test.StepVerifier;

class JwtServiceTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String OTHER_SECRET = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";

    private static GatewayProperties buildProps(String secret, String issuer, long expMinutes) {
        return new GatewayProperties(
                new GatewayProperties.Jwt(secret, issuer, expMinutes),
                new GatewayProperties.Users("admin", "admin123", "analyste", "analyste123"),
                new GatewayProperties.Cors("http://localhost:3000"),
                new GatewayProperties.RateLimit(600, 10)
        );
    }

    @Test
    void shouldIssueAndValidateTokenWithExpectedClaims() {
        GatewayProperties props = buildProps(VALID_SECRET, "urbanflow-gateway", 60);
        JwtService jwtService = new JwtService(props);
        ReactiveJwtDecoder decoder = new SecurityConfig().reactiveJwtDecoder(jwtService, props);

        JwtService.IssuedToken issued = jwtService.issueToken("analyste", "ANALYSTE");
        assertThat(issued.expiresInSeconds()).isEqualTo(3600L);
        assertThat(issued.token()).isNotBlank();

        StepVerifier.create(decoder.decode(issued.token()))
                .assertNext((Jwt jwt) -> {
                    assertThat(jwt.getSubject()).isEqualTo("analyste");
                    assertThat(jwt.getClaimAsString("role")).isEqualTo("ANALYSTE");
                    assertThat(jwt.getClaimAsString("iss")).isEqualTo("urbanflow-gateway");
                    assertThat(jwt.getIssuedAt()).isNotNull();
                    assertThat(jwt.getExpiresAt()).isEqualTo(jwt.getIssuedAt().plusSeconds(3600));
                })
                .verifyComplete();
    }

    @Test
    void shouldRejectExpiredToken() {
        GatewayProperties props = buildProps(VALID_SECRET, "urbanflow-gateway", 60);
        Clock pastClock = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        JwtService pastJwtService = new JwtService(props, pastClock);

        JwtService currentJwtService = new JwtService(props);
        ReactiveJwtDecoder decoder = new SecurityConfig().reactiveJwtDecoder(currentJwtService, props);

        String expiredToken = pastJwtService.issueToken("analyste", "ANALYSTE").token();

        StepVerifier.create(decoder.decode(expiredToken))
                .expectError(JwtException.class)
                .verify();
    }

    @Test
    void shouldRejectTokenSignedWithWrongSecret() {
        GatewayProperties validProps = buildProps(VALID_SECRET, "urbanflow-gateway", 60);
        GatewayProperties otherProps = buildProps(OTHER_SECRET, "urbanflow-gateway", 60);

        JwtService otherSigner = new JwtService(otherProps);
        String wrongSigToken = otherSigner.issueToken("admin", "ADMIN").token();

        JwtService validJwtService = new JwtService(validProps);
        ReactiveJwtDecoder decoder = new SecurityConfig().reactiveJwtDecoder(validJwtService, validProps);

        StepVerifier.create(decoder.decode(wrongSigToken))
                .expectError(JwtException.class)
                .verify();
    }

    @Test
    void shouldRejectAlgNoneToken() {
        GatewayProperties props = buildProps(VALID_SECRET, "urbanflow-gateway", 60);
        JwtService jwtService = new JwtService(props);
        ReactiveJwtDecoder decoder = new SecurityConfig().reactiveJwtDecoder(jwtService, props);

        long now = Instant.now().getEpochSecond();
        String headerJson = "{\"alg\":\"none\",\"typ\":\"JWT\"}";
        String payloadJson = "{\"iss\":\"urbanflow-gateway\",\"sub\":\"admin\",\"role\":\"ADMIN\",\"iat\":"
                + now + ",\"exp\":" + (now + 3600) + "}";
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String algNoneToken = b64.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8))
                + "."
                + b64.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8))
                + ".";

        StepVerifier.create(decoder.decode(algNoneToken))
                .expectError(JwtException.class)
                .verify();
    }

    @Test
    void shouldRejectTokenWithWrongIssuer() {
        GatewayProperties wrongIssuerProps = buildProps(VALID_SECRET, "forged-issuer", 60);
        JwtService wrongIssuerSigner = new JwtService(wrongIssuerProps);
        String badIssuerToken = wrongIssuerSigner.issueToken("admin", "ADMIN").token();

        GatewayProperties expectedProps = buildProps(VALID_SECRET, "urbanflow-gateway", 60);
        JwtService jwtService = new JwtService(expectedProps);
        ReactiveJwtDecoder decoder = new SecurityConfig().reactiveJwtDecoder(jwtService, expectedProps);

        StepVerifier.create(decoder.decode(badIssuerToken))
                .expectError(JwtException.class)
                .verify();
    }

    @Test
    void shouldFailStartupWhenSecretIsMissingOrTooShort() {
        GatewayProperties shortProps = buildProps("short-secret-under-32-bytes", "urbanflow-gateway", 60);
        assertThatThrownBy(() -> new JwtService(shortProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");

        GatewayProperties emptyProps = buildProps("", "urbanflow-gateway", 60);
        assertThatThrownBy(() -> new JwtService(emptyProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }
}
