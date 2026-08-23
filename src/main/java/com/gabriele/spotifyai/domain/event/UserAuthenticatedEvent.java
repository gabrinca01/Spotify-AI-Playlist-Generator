package com.gabriele.spotifyai.domain.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain event emitted when a user successfully authenticates via Spotify OAuth.
 *
 * <p>Placeholder for downstream reactions (analytics, welcome email, audit enrichment).
 */
public record UserAuthenticatedEvent(
        UUID eventId,
        Instant occurredAt,
        String aggregateId,
        String spotifyUserId,
        boolean newlyRegistered) implements DomainEvent {

    /**
     * Creates a new authentication event for the given user.
     *
     * @param userId          internal user identifier
     * @param spotifyUserId   Spotify user identifier
     * @param newlyRegistered whether this login created a new local user
     * @return a {@link UserAuthenticatedEvent}
     */
    public static UserAuthenticatedEvent of(String userId, String spotifyUserId, boolean newlyRegistered) {
        return new UserAuthenticatedEvent(
                UUID.randomUUID(),
                Instant.now(),
                userId,
                spotifyUserId,
                newlyRegistered);
    }
}
