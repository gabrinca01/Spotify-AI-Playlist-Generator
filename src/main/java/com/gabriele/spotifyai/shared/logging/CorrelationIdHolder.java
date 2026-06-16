package com.gabriele.spotifyai.shared.logging;

import java.util.UUID;

/**
 * Thread-local holder for request correlation IDs.
 *
 * <p>Populated by {@link CorrelationIdFilter} at request entry,
 * consumed by logging, exception handling, and audit trail.
 */
public final class CorrelationIdHolder {

    private static final ThreadLocal<String> CORRELATION_ID = new ThreadLocal<>();

    private CorrelationIdHolder() {}

    /**
     * Sets the correlation ID for the current request thread.
     *
     * @param correlationId the correlation ID
     */
    public static void set(String correlationId) {
        CORRELATION_ID.set(correlationId);
    }

    /**
     * Gets the correlation ID for the current request thread.
     *
     * @return correlation ID or a generated fallback
     */
    public static String get() {
        String id = CORRELATION_ID.get();
        return id != null ? id : "unknown";
    }

    /**
     * Generates and sets a new correlation ID.
     *
     * @return the generated correlation ID
     */
    public static String generateAndSet() {
        String id = UUID.randomUUID().toString();
        set(id);
        return id;
    }

    /**
     * Clears the correlation ID after request completion.
     */
    public static void clear() {
        CORRELATION_ID.remove();
    }
}
