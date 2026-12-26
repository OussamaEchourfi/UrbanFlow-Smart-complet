package com.urbanflow.gateway.security;

import com.urbanflow.gateway.auth.JwtService;
import com.urbanflow.gateway.auth.UserDirectory;
import com.urbanflow.gateway.config.GatewayProperties;
import com.urbanflow.gateway.error.ErrorResponseWriter;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.web.cors.reactive.CorsConfigurationSource;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public ReactiveJwtDecoder reactiveJwtDecoder(JwtService jwtService, GatewayProperties properties) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                .withSecretKey(jwtService.getSecretKey())
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        OAuth2TokenValidator<Jwt> requiredClaimsValidator = token -> {
            if (token.getExpiresAt() == null) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Le claim d'expiration (exp) est obligatoire", null));
            }
            if (token.getSubject() == null || token.getSubject().isBlank()) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Le sujet (sub) est obligatoire", null));
            }
            String role = token.getClaimAsString("role");
            if (role == null || role.isBlank()) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Le claim role est obligatoire", null));
            }
            return OAuth2TokenValidatorResult.success();
        };

        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                requiredClaimsValidator,
                new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator(properties.jwt().issuer())
        );
        decoder.setJwtValidator(validator);
        return decoder;
    }

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http,
            ReactiveJwtDecoder jwtDecoder,
            ErrorResponseWriter errorWriter,
            CorsConfigurationSource corsConfigurationSource) {

        ServerAuthenticationEntryPoint unauthorizedEntryPoint = (exchange, ex) ->
                errorWriter.write(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentification requise ou jeton JWT invalide");

        ServerAccessDeniedHandler forbiddenHandler = (exchange, ex) ->
                errorWriter.write(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN", "Droits insuffisants pour accéder à cette ressource");

        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(unauthorizedEntryPoint)
                        .accessDeniedHandler(forbiddenHandler))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(unauthorizedEntryPoint)
                        .accessDeniedHandler(forbiddenHandler)
                        .jwt(jwt -> jwt
                                .jwtDecoder(jwtDecoder)
                                .jwtAuthenticationConverter(new JwtRoleConverter())))
                .authorizeExchange(auth -> auth
                        // 1. Accès publics
                        .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .pathMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .pathMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()

                        // 2. ADMIN uniquement
                        .pathMatchers(HttpMethod.POST, "/api/sensors", "/api/sensors/**", "/api/edges", "/api/edges/**", "/api/graph/import")
                        .hasRole(UserDirectory.ROLE_ADMIN)
                        .pathMatchers(HttpMethod.PUT, "/api/sensors", "/api/sensors/**", "/api/edges", "/api/edges/**")
                        .hasRole(UserDirectory.ROLE_ADMIN)
                        .pathMatchers(HttpMethod.DELETE, "/api/sensors", "/api/sensors/**", "/api/edges", "/api/edges/**")
                        .hasRole(UserDirectory.ROLE_ADMIN)
                        .pathMatchers("/api/data", "/api/data/**")
                        .hasRole(UserDirectory.ROLE_ADMIN)

                        // 3. ANALYSTE ou ADMIN
                        .pathMatchers(HttpMethod.GET,
                                "/api/sensors", "/api/sensors/**",
                                "/api/edges", "/api/edges/**",
                                "/api/graph", "/api/graph/**",
                                "/api/observations", "/api/observations/**")
                        .hasAnyRole(UserDirectory.ROLE_ANALYSTE, UserDirectory.ROLE_ADMIN)
                        .pathMatchers("/api/predictions", "/api/predictions/**")
                        .hasAnyRole(UserDirectory.ROLE_ANALYSTE, UserDirectory.ROLE_ADMIN)
                        .pathMatchers(HttpMethod.GET, "/api/auth/me")
                        .hasAnyRole(UserDirectory.ROLE_ANALYSTE, UserDirectory.ROLE_ADMIN)

                        // 4. Méthodes non autorisées sur les familles d'endpoints connues -> refus (401 sans jeton, 403 avec jeton)
                        .pathMatchers(
                                "/api/sensors", "/api/sensors/**",
                                "/api/edges", "/api/edges/**",
                                "/api/graph", "/api/graph/**",
                                "/api/observations", "/api/observations/**",
                                "/api/auth", "/api/auth/**")
                        .denyAll()

                        // Toute autre route requiert un rôle valide (401 sans jeton, 403 rôle inconnu, 404 ROUTE_NOT_FOUND si route inexistante)
                        .anyExchange().hasAnyRole(UserDirectory.ROLE_ANALYSTE, UserDirectory.ROLE_ADMIN))
                .build();
    }
}
