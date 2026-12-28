package com.gabriele.spotifyai.shared.exception;

/**
 * Thrown when a resource exists but the requested lifecycle transition is not allowed.
 */
public class ConflictException extends BusinessException {

    public ConflictException(String message) {
        super("CONFLICT", message);
    }
}
