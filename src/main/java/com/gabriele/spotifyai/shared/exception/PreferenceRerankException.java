package com.gabriele.spotifyai.shared.exception;

import lombok.Getter;

/**
 * Failure while scoring query-memory pairs with the experimental cross-encoder.
 *
 * <p>The message never contains the query, the preference text, or the response body.
 */
@Getter
public class PreferenceRerankException extends BusinessException {

    private final boolean permanent;

    private PreferenceRerankException(String errorCode, String message, boolean permanent) {
        super(errorCode, message);
        this.permanent = permanent;
    }

    public static PreferenceRerankException permanent(String errorCode, String message) {
        return new PreferenceRerankException(errorCode, message, true);
    }

    public static PreferenceRerankException transientFailure(String errorCode, String message) {
        return new PreferenceRerankException(errorCode, message, false);
    }
}
