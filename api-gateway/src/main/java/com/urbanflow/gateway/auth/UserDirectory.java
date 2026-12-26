package com.urbanflow.gateway.auth;

import com.urbanflow.gateway.config.GatewayProperties;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class UserDirectory {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_ANALYSTE = "ANALYSTE";

    private final PasswordEncoder passwordEncoder;
    private final Map<String, UserAccount> accounts;
    private final String dummyPasswordHash;

    public UserDirectory(GatewayProperties properties, PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
        GatewayProperties.Users users = properties.users();
        if (users == null
                || isBlank(users.adminUsername())
                || isBlank(users.adminPassword())
                || isBlank(users.analystUsername())
                || isBlank(users.analystPassword())) {
            throw new IllegalStateException(
                    "Configuration incomplète des comptes Gateway : GATEWAY_ADMIN_USERNAME/PASSWORD et GATEWAY_ANALYST_USERNAME/PASSWORD sont obligatoires.");
        }

        String adminUser = users.adminUsername().trim();
        String analystUser = users.analystUsername().trim();
        if (adminUser.equals(analystUser)) {
            throw new IllegalStateException(
                    "GATEWAY_ADMIN_USERNAME et GATEWAY_ANALYST_USERNAME doivent être distincts.");
        }

        this.accounts = Map.of(
                adminUser, new UserAccount(adminUser, passwordEncoder.encode(users.adminPassword()), ROLE_ADMIN),
                analystUser, new UserAccount(analystUser, passwordEncoder.encode(users.analystPassword()), ROLE_ANALYSTE)
        );
        this.dummyPasswordHash = passwordEncoder.encode("urbanflow-constant-time-dummy-password");
    }

    public Optional<UserAccount> authenticate(String username, String rawPassword) {
        String safePassword = rawPassword != null ? rawPassword : "";
        UserAccount account = username != null ? accounts.get(username) : null;
        if (account == null) {
            passwordEncoder.matches(safePassword, dummyPasswordHash);
            return Optional.empty();
        }
        if (passwordEncoder.matches(safePassword, account.passwordHash())) {
            return Optional.of(account);
        }
        return Optional.empty();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
