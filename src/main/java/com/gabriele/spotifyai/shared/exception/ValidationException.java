package com.gabriele.spotifyai.shared.exception;

/**
 * Thrown when input validation fails at the application or domain level.
 */
public class ValidationException extends BusinessException {

    public ValidationException(String message) {
        super("VALIDATION_ERROR", message);
    }

    public ValidationException(String field, String message) {
        super("VALIDATION_ERROR", "Validation failed for '%s': %s".formatted(field, message));
    }
}
