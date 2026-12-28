package com.gabriele.spotifyai.shared.exception;

import lombok.Getter;

/**
 * Failure while turning confirmed preference text into an embedding.
 *
 * <p>The message is safe to log and to show: it never contains preference text, the
 * vector, an API key, or the provider's response body. {@link #permanent} tells the
 * indexer whether another attempt can succeed.
 */
@Getter
public class PreferenceEmbeddingException extends BusinessException {

    private final boolean permanent;

    private PreferenceEmbeddingException(String errorCode, String message, boolean permanent) {
        super(errorCode, message);
        this.permanent = permanent;
    }

    public static PreferenceEmbeddingException permanent(String errorCode, String message) {
        return new PreferenceEmbeddingException(errorCode, message, true);
    }

    public static PreferenceEmbeddingException transientFailure(String errorCode, String message) {
        return new PreferenceEmbeddingException(errorCode, message, false);
    }
}
