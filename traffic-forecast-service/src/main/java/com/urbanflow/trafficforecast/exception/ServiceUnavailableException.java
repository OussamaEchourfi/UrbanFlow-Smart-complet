package com.urbanflow.trafficforecast.exception;

public class ServiceUnavailableException extends BusinessException {

    public ServiceUnavailableException(String code, String message) {
        super(code, message);
    }

    public ServiceUnavailableException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }
}
