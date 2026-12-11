package com.atharva.wallet.common;

import org.springframework.http.HttpStatus;

/**
 * Base class for expected business errors. Each subclass carries the HTTP status it maps to,
 * so {@link GlobalExceptionHandler} needs only one handler for all of them.
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
