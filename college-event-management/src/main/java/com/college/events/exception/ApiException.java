package com.college.events.exception;

import org.springframework.http.HttpStatus;

/**
 * Our own exception. Throw it anywhere in the controllers with a status
 * and a message; GlobalExceptionHandler turns it into a JSON reply.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
