package com.ec.app.microservices.entry;

/**
 * Thrown when the HN front page cannot be fetched (timeout, connection failure, non-2xx status).
 */
public class SourceUnavailableException extends RuntimeException {

    public SourceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
