package com.urbanflow.gateway.filter;

import java.util.Optional;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class IdentityHeadersGlobalFilter implements GlobalFilter, Ordered {

    public static final String HEADER_AUTH_USER = "X-Auth-User";
    public static final String HEADER_AUTH_ROLE = "X-Auth-Role";

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .map(Optional::ofNullable)
                .defaultIfEmpty(Optional.empty())
                .flatMap(optAuth -> {
                    ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                            .headers(headers -> sanitizeAndPopulateIdentity(headers, optAuth))
                            .build();
                    return chain.filter(exchange.mutate().request(mutatedRequest).build());
                });
    }

    private static void sanitizeAndPopulateIdentity(HttpHeaders headers, Optional<Authentication> optAuth) {
        // Toujours supprimer les en-têtes d'identité forgés par le client ainsi que Authorization
        headers.remove(HEADER_AUTH_USER);
        headers.remove(HEADER_AUTH_ROLE);
        headers.remove(HttpHeaders.AUTHORIZATION);

        optAuth.ifPresent(auth -> {
            if (auth instanceof JwtAuthenticationToken jwtAuth && auth.isAuthenticated()) {
                String subject = jwtAuth.getToken().getSubject();
                String role = jwtAuth.getToken().getClaimAsString("role");
                if (subject != null && !subject.isBlank()) {
                    headers.set(HEADER_AUTH_USER, subject);
                }
                if (role != null && !role.isBlank()) {
                    headers.set(HEADER_AUTH_ROLE, role);
                }
            }
        });
    }
}
