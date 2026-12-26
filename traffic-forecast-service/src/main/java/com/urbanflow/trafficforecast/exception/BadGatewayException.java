package com.urbanflow.trafficforecast.exception;

public class BadGatewayException extends BusinessException {

    public BadGatewayException(String code, String message, Throwable cause) {
        super(code, message, cause);
    }
}
