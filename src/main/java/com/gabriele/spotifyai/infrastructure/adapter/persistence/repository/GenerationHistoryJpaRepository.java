package com.gabriele.spotifyai.infrastructure.adapter.persistence.repository;

import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.GenerationHistoryEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for generation history.
 */
public interface GenerationHistoryJpaRepository extends JpaRepository<GenerationHistoryEntity, UUID> {

    List<GenerationHistoryEntity> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
}
