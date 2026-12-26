package com.urbanflow.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "urbanflow.gateway")
public record GatewayProperties(
        Jwt jwt,
        Users users,
        Cors cors,
        RateLimit rateLimit
) {
    public record Jwt(
            String secret,
            String issuer,
            long expirationMinutes
    ) {
        public Jwt {
            if (issuer == null || issuer.isBlank()) {
                issuer = "urbanflow-gateway";
            }
            if (expirationMinutes <= 0) {
                expirationMinutes = 60;
            }
        }
    }

    public record Users(
            String adminUsername,
            String adminPassword,
            String analystUsername,
            String analystPassword
    ) {
    }

    public record Cors(
            String allowedOrigins
    ) {
        public Cors {
            if (allowedOrigins == null || allowedOrigins.isBlank()) {
                allowedOrigins = "http://localhost:3000";
            }
        }
    }

    public record RateLimit(
            int apiPerMinute,
            int loginPerMinute
    ) {
    }
}
