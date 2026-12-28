package com.internshipradar.web;

import org.springframework.http.HttpStatus;

/** Throw from a controller to answer with this status and a short, safe message. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
