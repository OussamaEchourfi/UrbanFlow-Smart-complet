package com.urbanflow.gateway.auth;

public record UserAccount(
        String username,
        String passwordHash,
        String role
) {
}
