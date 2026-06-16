package com.gabriele.spotifyai.domain.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Marker interface for domain events.
 *
 * <p>Domain events represent significant business occurrences within aggregates.
 * They enable audit trails, eventual consistency, and decoupled reactions.
 */
public interface DomainEvent {

    /**
     * Unique identifier for this event instance.
     *
     * @return event ID
     */
    UUID eventId();

    /**
     * Timestamp when the event occurred.
     *
     * @return occurrence instant
     */
    Instant occurredAt();

    /**
     * Aggregate identifier that emitted this event.
     *
     * @return aggregate ID as string
     */
    String aggregateId();
}
