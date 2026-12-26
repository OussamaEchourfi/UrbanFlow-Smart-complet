package com.urbanflow.gateway.filter;

import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdGlobalFilter implements WebFilter {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String TRACE_ID_ATTR = "traceId";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String incoming = exchange.getRequest().getHeaders().getFirst(TRACE_ID_HEADER);
        String traceId = (incoming == null || incoming.isBlank())
                ? UUID.randomUUID().toString()
                : incoming.trim();

        exchange.getAttributes().put(TRACE_ID_ATTR, traceId);

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .headers(headers -> headers.set(TRACE_ID_HEADER, traceId))
                .build();

        ServerWebExchange mutatedExchange = exchange.mutate().request(mutatedRequest).build();
        mutatedExchange.getResponse().getHeaders().set(TRACE_ID_HEADER, traceId);
        mutatedExchange.getResponse().beforeCommit(() -> {
            mutatedExchange.getResponse().getHeaders().set(TRACE_ID_HEADER, traceId);
            return Mono.empty();
        });

        return chain.filter(mutatedExchange)
                .doFirst(() -> MDC.put(TRACE_ID_ATTR, traceId))
                .doFinally(signal -> MDC.remove(TRACE_ID_ATTR))
                .contextWrite(ctx -> ctx.put(TRACE_ID_ATTR, traceId));
    }

    public static String resolveTraceId(ServerWebExchange exchange) {
        Object attr = exchange.getAttribute(TRACE_ID_ATTR);
        if (attr instanceof String s && !s.isBlank()) {
            return s;
        }
        String header = exchange.getRequest().getHeaders().getFirst(TRACE_ID_HEADER);
        if (header != null && !header.isBlank()) {
            return header.trim();
        }
        String generated = UUID.randomUUID().toString();
        exchange.getAttributes().put(TRACE_ID_ATTR, generated);
        return generated;
    }
}
