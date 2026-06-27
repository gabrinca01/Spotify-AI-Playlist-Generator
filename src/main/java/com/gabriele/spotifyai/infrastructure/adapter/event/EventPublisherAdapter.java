package com.gabriele.spotifyai.infrastructure.adapter.event;

import com.gabriele.spotifyai.application.port.out.EventPublisherPort;
import com.gabriele.spotifyai.domain.audit.AuditEntry;
import com.gabriele.spotifyai.domain.event.DomainEvent;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.AuditLogEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.AuditLogJpaRepository;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Event publisher adapter for domain events and audit trail persistence.
 *
 * <p>Domain events are published via Spring ApplicationEventPublisher
 * for in-process handlers. Audit entries are persisted synchronously
 * for compliance requirements.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class EventPublisherAdapter implements EventPublisherPort {

    private final ApplicationEventPublisher applicationEventPublisher;
    private final AuditLogJpaRepository auditLogJpaRepository;

    @Override
    public void publish(DomainEvent event) {
        log.info("Publishing domain event: type={}, aggregateId={}, correlationId={}",
                event.getClass().getSimpleName(), event.aggregateId(), event.eventId());
        // TODO: wrap in ApplicationEvent and publish
        // applicationEventPublisher.publishEvent(new DomainEventWrapper(event));
    }

    @Override
    public void recordAudit(AuditEntry entry) {
        log.debug("Recording audit entry: action={}, resource={}/{}",
                entry.action(), entry.resourceType(), entry.resourceId());
        var entity = AuditLogEntity.builder()
                .id(entry.id())
                .userId(entry.userId())
                .action(entry.action())
                .resourceType(entry.resourceType())
                .resourceId(entry.resourceId())
                .correlationId(entry.correlationId())
                .details(entry.details())
                .occurredAt(entry.occurredAt())
                .build();
        auditLogJpaRepository.save(entity);
    }
}
