package com.analytics.sps.exception;

/** The request is understood but its content is wrong - e.g. an unknown feature name. Maps to 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
