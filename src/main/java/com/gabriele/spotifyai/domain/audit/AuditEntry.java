package com.gabriele.spotifyai.domain.audit;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable audit record for compliance and debugging.
 *
 * <p>Captures who did what, when, and in which request context.
 * Stored by infrastructure audit adapter — not a domain aggregate.
 *
 * @param id            audit record ID
 * @param userId        acting user ID
 * @param action        action performed (e.g. PLAYLIST_CREATED)
 * @param resourceType  affected resource type
 * @param resourceId    affected resource ID
 * @param correlationId request correlation ID
 * @param details       sanitized action details (JSON)
 * @param occurredAt    timestamp
 */
public record AuditEntry(
        UUID id,
        String userId,
        String action,
        String resourceType,
        String resourceId,
        String correlationId,
        String details,
        Instant occurredAt) {

    /**
     * Creates a new audit entry for a domain action.
     */
    public static AuditEntry create(
            String userId,
            String action,
            String resourceType,
            String resourceId,
            String correlationId,
            String details) {
        return new AuditEntry(
                UUID.randomUUID(),
                userId,
                action,
                resourceType,
                resourceId,
                correlationId,
                details,
                Instant.now());
    }
}
