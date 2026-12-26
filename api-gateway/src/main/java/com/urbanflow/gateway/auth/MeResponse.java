package com.urbanflow.gateway.auth;

public record MeResponse(
        String username,
        String role
) {
}
