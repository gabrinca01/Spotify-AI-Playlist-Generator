package com.gabriele.spotifyai.infrastructure.adapter.persistence.repository;

import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.GenerationRequestEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for generation requests.
 */
public interface GenerationRequestJpaRepository extends JpaRepository<GenerationRequestEntity, UUID> {

    Optional<GenerationRequestEntity> findFirstByUserIdAndResultingPlaylistIdOrderByCreatedAtDesc(
            UUID userId, String playlistId);
}
