package com.cloudops.platform.common.exception;

import org.springframework.http.HttpStatus;

public class CloudOpsException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public CloudOpsException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public CloudOpsException(HttpStatus status, String code, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
