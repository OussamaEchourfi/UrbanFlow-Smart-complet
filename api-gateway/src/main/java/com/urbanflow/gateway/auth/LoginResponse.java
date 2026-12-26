package com.urbanflow.gateway.auth;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String role
) {
}
