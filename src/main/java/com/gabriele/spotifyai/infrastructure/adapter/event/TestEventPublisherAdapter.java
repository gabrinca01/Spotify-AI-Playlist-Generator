package com.gabriele.spotifyai.infrastructure.adapter.event;

import com.gabriele.spotifyai.application.port.out.EventPublisherPort;
import com.gabriele.spotifyai.domain.audit.AuditEntry;
import com.gabriele.spotifyai.domain.event.DomainEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Test profile event publisher that avoids database dependencies.
 */
@Slf4j
@Profile("test")
@Primary
@Component
public class TestEventPublisherAdapter implements EventPublisherPort {

    @Override
    public void publish(DomainEvent event) {
        log.debug("Test event published: type={}", event.getClass().getSimpleName());
    }

    @Override
    public void recordAudit(AuditEntry entry) {
        log.debug("Test audit recorded: action={}", entry.action());
    }
}
