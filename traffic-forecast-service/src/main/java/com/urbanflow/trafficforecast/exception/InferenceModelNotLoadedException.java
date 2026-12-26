package com.urbanflow.trafficforecast.exception;

public class InferenceModelNotLoadedException extends RuntimeException {

    public InferenceModelNotLoadedException(String message, Throwable cause) {
        super(message, cause);
    }
}
