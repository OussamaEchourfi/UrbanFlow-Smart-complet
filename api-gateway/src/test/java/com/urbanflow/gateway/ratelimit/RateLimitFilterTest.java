package com.urbanflow.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanflow.gateway.error.ErrorResponseWriter;
import com.urbanflow.gateway.filter.RateLimitGlobalFilter;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

class RateLimitFilterTest {

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @Test
    void shouldAllowNRequestsRejectNPlusOneAndResetAfterWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-26T12:00:00Z"));
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(3, clock);

        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("user:analyste").allowed()).isTrue();
        }

        InMemoryRateLimiter.Decision fourth = limiter.tryAcquire("user:analyste");
        assertThat(fourth.allowed()).isFalse();
        assertThat(fourth.retryAfterSeconds()).isBetween(1L, 60L);

        clock.advance(Duration.ofSeconds(60));
        assertThat(limiter.tryAcquire("user:analyste").allowed()).isTrue();
    }

    @Test
    void zeroOrNegativeLimitShouldDisableRateLimiting() {
        InMemoryRateLimiter disabledZero = new InMemoryRateLimiter(0);
        InMemoryRateLimiter disabledNeg = new InMemoryRateLimiter(-5);

        for (int i = 0; i < 50; i++) {
            assertThat(disabledZero.tryAcquire("ip:127.0.0.1").allowed()).isTrue();
            assertThat(disabledNeg.tryAcquire("ip:127.0.0.1").allowed()).isTrue();
        }
        assertThat(disabledZero.activeKeyCount()).isZero();
    }

    @Test
    void purgeExpiredShouldCleanInactiveKeys() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-26T12:00:00Z"));
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(5, clock);

        limiter.tryAcquire("ip:10.0.0.1");
        limiter.tryAcquire("ip:10.0.0.2");
        assertThat(limiter.activeKeyCount()).isEqualTo(2);

        clock.advance(Duration.ofSeconds(61));
        int removed = limiter.purgeExpired();
        assertThat(removed).isEqualTo(2);
        assertThat(limiter.activeKeyCount()).isZero();
    }

    @Test
    void filterShouldReturn429WithRetryAfterWhenLoginLimitExceeded() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-26T12:00:00Z"));
        InMemoryRateLimiter apiLimiter = new InMemoryRateLimiter(100, clock);
        InMemoryRateLimiter loginLimiter = new InMemoryRateLimiter(2, clock);

        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        RateLimitGlobalFilter filter = new RateLimitGlobalFilter(apiLimiter, loginLimiter, new ErrorResponseWriter(mapper));

        AtomicInteger passedCalls = new AtomicInteger(0);
        WebFilterChain chain = exchange -> {
            passedCalls.incrementAndGet();
            return Mono.empty();
        };

        for (int i = 0; i < 2; i++) {
            MockServerWebExchange ex = MockServerWebExchange.from(
                    MockServerHttpRequest.post("/api/auth/login")
                            .remoteAddress(new InetSocketAddress("192.168.1.50", 54321))
                            .build());
            filter.filter(ex, chain).block();
            assertThat(ex.getResponse().getStatusCode()).isNull();
        }
        assertThat(passedCalls.get()).isEqualTo(2);

        MockServerWebExchange blockedEx = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/login")
                        .remoteAddress(new InetSocketAddress("192.168.1.50", 54321))
                        .build());
        filter.filter(blockedEx, chain).block();

        assertThat(passedCalls.get()).isEqualTo(2);
        assertThat(blockedEx.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blockedEx.getResponse().getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotBlank();
        assertThat(blockedEx.getResponse().getBodyAsString().block()).contains("RATE_LIMITED");
    }
}
