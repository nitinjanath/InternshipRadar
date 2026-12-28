package com.internshipradar.ingest;

/**
 * A source couldn't be read (network error, HTTP error, unexpected format).
 * rawResponse, when present, is kept in fetch_log so a format change can be debugged later.
 */
public class SourceException extends Exception {

    private final String rawResponse;

    public SourceException(String message, String rawResponse, Throwable cause) {
        super(message, cause);
        this.rawResponse = rawResponse;
    }

    public SourceException(String message, String rawResponse) {
        this(message, rawResponse, null);
    }

    public String rawResponse() {
        return rawResponse;
    }
}
