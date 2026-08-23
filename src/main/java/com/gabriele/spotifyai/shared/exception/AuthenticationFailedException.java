package com.gabriele.spotifyai.shared.exception;

/**
 * Raised when Spotify OAuth login cannot be completed.
 */
public class AuthenticationFailedException extends BusinessException {

    public AuthenticationFailedException(String message) {
        super("AUTHENTICATION_FAILED", message);
    }

    public AuthenticationFailedException(String message, Throwable cause) {
        super("AUTHENTICATION_FAILED", message, cause);
    }
}
