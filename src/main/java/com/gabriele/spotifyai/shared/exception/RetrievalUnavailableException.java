package com.gabriele.spotifyai.shared.exception;

/**
 * Preference retrieval cannot complete. Used for disabled features and for
 * infrastructure failures surfaced through the list-based {@code search()} API.
 */
public class RetrievalUnavailableException extends BusinessException {

    public RetrievalUnavailableException() {
        super("RETRIEVAL_UNAVAILABLE", "Preference retrieval is not available");
    }

    public RetrievalUnavailableException(String errorCode, String message) {
        super(
                errorCode == null || errorCode.isBlank() ? "RETRIEVAL_UNAVAILABLE" : errorCode,
                message == null || message.isBlank() ? "Preference retrieval is not available" : message);
    }
}
