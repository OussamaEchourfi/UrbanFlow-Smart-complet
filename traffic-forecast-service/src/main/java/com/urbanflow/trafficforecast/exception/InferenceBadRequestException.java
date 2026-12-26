package com.urbanflow.trafficforecast.exception;

public class InferenceBadRequestException extends RuntimeException {

    public InferenceBadRequestException(String message, Throwable cause) {
        super(message, cause);
    }
}
