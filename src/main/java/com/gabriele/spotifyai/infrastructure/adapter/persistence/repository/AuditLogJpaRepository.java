package com.gabriele.spotifyai.infrastructure.adapter.persistence.repository;

import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.AuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Spring Data JPA repository for audit log entries.
 */
public interface AuditLogJpaRepository extends JpaRepository<AuditLogEntity, UUID> {
}
