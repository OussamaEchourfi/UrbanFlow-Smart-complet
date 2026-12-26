package com.urbanflow.gateway.error;

import com.urbanflow.gateway.filter.TraceIdGlobalFilter;
import io.netty.channel.ConnectTimeoutException;
import io.netty.handler.timeout.ReadTimeoutException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.codec.DecodingException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.resource.NoResourceFoundException;
import org.springframework.web.server.MethodNotAllowedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.PrematureCloseException;

@Component
@Order(-2)
public class GlobalErrorWebExceptionHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalErrorWebExceptionHandler.class);

    private final ErrorResponseWriter errorWriter;

    public GlobalErrorWebExceptionHandler(ErrorResponseWriter errorWriter) {
        this.errorWriter = errorWriter;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(ex);
        }

        if (ex instanceof InvalidCredentialsException) {
            return errorWriter.write(exchange, HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", ex.getMessage());
        }

        if (ex instanceof WebExchangeBindException bindEx) {
            String details = bindEx.getBindingResult().getFieldErrors().stream()
                    .map(GlobalErrorWebExceptionHandler::formatFieldError)
                    .collect(Collectors.joining("; "));
            if (details.isBlank()) {
                details = "Requête invalide";
            }
            return errorWriter.write(exchange, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", details);
        }

        if (ex instanceof ServerWebInputException || ex instanceof DecodingException) {
            return errorWriter.write(exchange, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Corps ou paramètres de requête invalides");
        }

        if (ex instanceof MethodNotAllowedException) {
            return errorWriter.write(exchange, HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "Méthode HTTP non autorisée");
        }

        if (isTimeout(ex)) {
            return errorWriter.write(exchange, HttpStatus.GATEWAY_TIMEOUT, "GATEWAY_TIMEOUT", "Délai d'attente dépassé vers le service aval");
        }

        if (isDownstreamUnavailable(ex)) {
            return errorWriter.write(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Service aval indisponible");
        }

        if (ex instanceof NoResourceFoundException) {
            String path = exchange.getRequest().getPath().value();
            return errorWriter.write(exchange, HttpStatus.NOT_FOUND, "ROUTE_NOT_FOUND", "Route introuvable : " + path);
        }

        if (ex instanceof ResponseStatusException rse) {
            HttpStatusCode statusCode = rse.getStatusCode();
            if (statusCode.value() == HttpStatus.NOT_FOUND.value()) {
                String path = exchange.getRequest().getPath().value();
                return errorWriter.write(exchange, HttpStatus.NOT_FOUND, "ROUTE_NOT_FOUND", "Route introuvable : " + path);
            }
            if (statusCode.value() == HttpStatus.GATEWAY_TIMEOUT.value()) {
                return errorWriter.write(exchange, HttpStatus.GATEWAY_TIMEOUT, "GATEWAY_TIMEOUT", "Délai d'attente dépassé vers le service aval");
            }
            if (statusCode.value() == HttpStatus.SERVICE_UNAVAILABLE.value()) {
                return errorWriter.write(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Service aval indisponible");
            }
            if (statusCode.value() == HttpStatus.BAD_REQUEST.value()) {
                return errorWriter.write(exchange, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Requête invalide");
            }
        }

        String traceId = TraceIdGlobalFilter.resolveTraceId(exchange);
        log.error("Erreur non gérée sur {} [traceId={}] : {}",
                exchange.getRequest().getPath().value(), traceId, ex.getClass().getName());
        return errorWriter.write(exchange, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Erreur interne de la passerelle");
    }

    private static String formatFieldError(FieldError fe) {
        return fe.getField() + ": " + (fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "invalide");
    }

    private static boolean isTimeout(Throwable ex) {
        Throwable cur = ex;
        int depth = 0;
        while (cur != null && depth++ < 10) {
            if (cur instanceof TimeoutException || cur instanceof ReadTimeoutException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private static boolean isDownstreamUnavailable(Throwable ex) {
        Throwable cur = ex;
        int depth = 0;
        while (cur != null && depth++ < 10) {
            if (cur instanceof ConnectException
                    || cur instanceof ConnectTimeoutException
                    || cur instanceof UnknownHostException
                    || cur instanceof PrematureCloseException
                    || cur instanceof WebClientRequestException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }
}
