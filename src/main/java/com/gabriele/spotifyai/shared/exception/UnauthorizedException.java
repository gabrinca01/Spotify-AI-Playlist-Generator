package com.gabriele.spotifyai.shared.exception;

/**
 * Thrown when authentication fails or the user lacks required permissions.
 */
public class UnauthorizedException extends BusinessException {

    public UnauthorizedException(String message) {
        super("UNAUTHORIZED", message);
    }

    public UnauthorizedException() {
        super("UNAUTHORIZED", "Authentication required");
    }
}
