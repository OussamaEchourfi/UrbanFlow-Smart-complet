package com.urbanflow.trafficforecast.exception;

public class InferenceTimeoutException extends RuntimeException {

    public InferenceTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
