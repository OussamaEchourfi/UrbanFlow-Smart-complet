package com.urbanflow.gateway.filter;

import com.urbanflow.gateway.config.GatewayProperties;
import com.urbanflow.gateway.error.ErrorResponseWriter;
import com.urbanflow.gateway.ratelimit.InMemoryRateLimiter;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
@Order(-50)
public class RateLimitGlobalFilter implements WebFilter {

    private final InMemoryRateLimiter apiLimiter;
    private final InMemoryRateLimiter loginLimiter;
    private final ErrorResponseWriter errorWriter;

    @Autowired
    public RateLimitGlobalFilter(GatewayProperties properties, ErrorResponseWriter errorWriter) {
        this(
                new InMemoryRateLimiter(properties.rateLimit().apiPerMinute(), Clock.systemUTC()),
                new InMemoryRateLimiter(properties.rateLimit().loginPerMinute(), Clock.systemUTC()),
                errorWriter
        );
    }

    public RateLimitGlobalFilter(
            InMemoryRateLimiter apiLimiter,
            InMemoryRateLimiter loginLimiter,
            ErrorResponseWriter errorWriter) {
        this.apiLimiter = apiLimiter;
        this.loginLimiter = loginLimiter;
        this.errorWriter = errorWriter;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        HttpMethod method = exchange.getRequest().getMethod();
        String path = exchange.getRequest().getPath().value();

        if (HttpMethod.OPTIONS.equals(method) || path.equals("/actuator/health") || path.startsWith("/actuator/health/")) {
            return chain.filter(exchange);
        }

        if (HttpMethod.POST.equals(method) && "/api/auth/login".equals(path)) {
            if (!loginLimiter.isEnabled()) {
                return chain.filter(exchange);
            }
            String key = "login-ip:" + extractClientIp(exchange);
            InMemoryRateLimiter.Decision decision = loginLimiter.tryAcquire(key);
            if (!decision.allowed()) {
                return rejectRateLimited(exchange, decision.retryAfterSeconds());
            }
            return chain.filter(exchange);
        }

        if (!apiLimiter.isEnabled()) {
            return chain.filter(exchange);
        }

        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .map(Optional::ofNullable)
                .defaultIfEmpty(Optional.empty())
                .flatMap(optAuth -> {
                    String key = resolveApiKey(exchange, optAuth);
                    InMemoryRateLimiter.Decision decision = apiLimiter.tryAcquire(key);
                    if (!decision.allowed()) {
                        return rejectRateLimited(exchange, decision.retryAfterSeconds());
                    }
                    return chain.filter(exchange);
                });
    }

    private Mono<Void> rejectRateLimited(ServerWebExchange exchange, long retryAfterSeconds) {
        exchange.getResponse().getHeaders().set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        return errorWriter.write(
                exchange,
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMITED",
                "Limite de requêtes dépassée. Réessayez dans " + retryAfterSeconds + " s.");
    }

    private static String resolveApiKey(ServerWebExchange exchange, Optional<Authentication> optAuth) {
        if (optAuth.isPresent()) {
            Authentication auth = optAuth.get();
            if (auth.isAuthenticated() && auth.getName() != null && !auth.getName().isBlank()) {
                return "user:" + auth.getName();
            }
        }
        return "ip:" + extractClientIp(exchange);
    }

    private static String extractClientIp(ServerWebExchange exchange) {
        InetSocketAddress remoteAddress = exchange.getRequest().getRemoteAddress();
        if (remoteAddress != null && remoteAddress.getAddress() != null) {
            return remoteAddress.getAddress().getHostAddress();
        }
        return "unknown";
    }
}
