package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.audit.AuditEntry;
import com.gabriele.spotifyai.domain.event.DomainEvent;

/**
 * Outbound port for publishing domain events and audit records.
 */
public interface EventPublisherPort {

    /**
     * Publishes a domain event for downstream processing.
     *
     * @param event the domain event
     */
    void publish(DomainEvent event);

    /**
     * Records an audit trail entry.
     *
     * @param entry the audit entry
     */
    void recordAudit(AuditEntry entry);
}
