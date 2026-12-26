package com.urbanflow.gateway.auth;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.urbanflow.gateway.config.GatewayProperties;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    public static final int MIN_SECRET_BYTES = 32;

    public record IssuedToken(String token, long expiresInSeconds) {
    }

    private final SecretKey secretKey;
    private final JwtEncoder jwtEncoder;
    private final String issuer;
    private final long expirationSeconds;
    private final Clock clock;

    @Autowired
    public JwtService(GatewayProperties properties) {
        this(properties, Clock.systemUTC());
    }

    public JwtService(GatewayProperties properties, Clock clock) {
        GatewayProperties.Jwt jwtProps = properties.jwt();
        if (jwtProps == null || jwtProps.secret() == null || jwtProps.secret().isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET est obligatoire et doit contenir au moins " + MIN_SECRET_BYTES + " octets.");
        }
        byte[] secretBytes = jwtProps.secret().getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET est trop court (" + secretBytes.length + " octets) : au moins "
                            + MIN_SECRET_BYTES + " octets sont requis pour HS256.");
        }
        this.secretKey = new SecretKeySpec(secretBytes, "HmacSHA256");
        this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(this.secretKey));
        this.issuer = jwtProps.issuer();
        this.expirationSeconds = jwtProps.expirationMinutes() * 60L;
        this.clock = clock;
    }

    public IssuedToken issueToken(String username, String role) {
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plusSeconds(expirationSeconds);

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(username)
                .claim("role", role)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .build();

        String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(tokenValue, expirationSeconds);
    }

    public SecretKey getSecretKey() {
        return secretKey;
    }

    public String getIssuer() {
        return issuer;
    }
}
