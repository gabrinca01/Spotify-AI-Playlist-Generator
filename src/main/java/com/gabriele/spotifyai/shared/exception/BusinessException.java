package com.gabriele.spotifyai.shared.exception;

import lombok.Getter;

/**
 * Base exception for all application-level errors.
 *
 * <p>Carries a machine-readable error code for API consumers.
 * Never expose internal stack traces or sensitive data in messages.
 */
@Getter
public abstract class BusinessException extends RuntimeException {

    private final String errorCode;

    protected BusinessException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    protected BusinessException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }
}
