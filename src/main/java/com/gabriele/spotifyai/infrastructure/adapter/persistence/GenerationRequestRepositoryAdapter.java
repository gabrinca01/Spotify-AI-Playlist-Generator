package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.GenerationRequestRepositoryPort;
import com.gabriele.spotifyai.domain.generation.GenerationRequestId;
import com.gabriele.spotifyai.domain.generation.PlaylistGenerationRequest;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.GenerationRequestJpaRepository;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence adapter implementing {@link GenerationRequestRepositoryPort}.
 */
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class GenerationRequestRepositoryAdapter implements GenerationRequestRepositoryPort {

    private final GenerationRequestJpaRepository generationRequestJpaRepository;

    @Override
    public PlaylistGenerationRequest save(PlaylistGenerationRequest request) {
        // TODO: map domain to entity, persist, map back
        return null;
    }

    @Override
    public Optional<PlaylistGenerationRequest> findById(GenerationRequestId requestId) {
        // TODO: find entity, map to domain
        return Optional.empty();
    }

    @Override
    public Optional<PlaylistGenerationRequest> findLatestByUserAndPlaylist(
            UserId userId, String playlistId) {
        return generationRequestJpaRepository
                .findFirstByUserIdAndResultingPlaylistIdOrderByCreatedAtDesc(
                        UUID.fromString(userId.value().value().toString()), playlistId)
                .map(entity -> null); // TODO: map to domain
    }
}
