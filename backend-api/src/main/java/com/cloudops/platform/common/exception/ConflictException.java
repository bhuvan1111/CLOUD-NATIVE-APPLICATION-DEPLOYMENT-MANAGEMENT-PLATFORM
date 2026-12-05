package com.cloudops.platform.common.exception;

import org.springframework.http.HttpStatus;

public class ConflictException extends CloudOpsException {
    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, "RESOURCE_CONFLICT", message);
    }
}
