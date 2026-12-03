package com.ec.app.microservices.entry;

/**
 * Thrown when HN answered but the page yielded no entries (layout change or error page).
 */
public class UnexpectedContentException extends RuntimeException {

    public UnexpectedContentException(String message) {
        super(message);
    }
}
