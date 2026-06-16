package com.gabriele.spotifyai.shared.exception;

import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * Standard API error response body.
 *
 * @param timestamp     error timestamp
 * @param status        HTTP status code
 * @param error         HTTP status reason
 * @param errorCode     application error code
 * @param message       human-readable message (safe for clients)
 * @param correlationId request correlation ID
 * @param fieldErrors   validation field errors (if applicable)
 */
@Builder
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String errorCode,
        String message,
        String correlationId,
        List<FieldError> fieldErrors) {

    /**
     * Individual field validation error.
     *
     * @param field   field name
     * @param message validation message
     */
    @Builder
    public record FieldError(String field, String message) {}
}
