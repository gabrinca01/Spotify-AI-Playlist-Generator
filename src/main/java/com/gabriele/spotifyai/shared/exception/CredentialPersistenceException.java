package com.gabriele.spotifyai.shared.exception;

/**
 * Raised when OAuth credentials cannot be persisted securely.
 */
public class CredentialPersistenceException extends BusinessException {

    public CredentialPersistenceException(String message) {
        super("CREDENTIAL_PERSISTENCE_FAILED", message);
    }

    public CredentialPersistenceException(String message, Throwable cause) {
        super("CREDENTIAL_PERSISTENCE_FAILED", message, cause);
    }
}
