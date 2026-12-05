package com.cloudops.platform.common.exception;

import org.springframework.http.HttpStatus;

public class CloudIntegrationException extends CloudOpsException {
    public CloudIntegrationException(HttpStatus status, String code, String message) {
        super(status, code, message);
    }

    public CloudIntegrationException(HttpStatus status, String code, String message, Throwable cause) {
        super(status, code, message, cause);
    }
}
