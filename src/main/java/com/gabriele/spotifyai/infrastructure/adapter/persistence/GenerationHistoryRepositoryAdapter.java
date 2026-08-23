package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.GenerationHistoryRepositoryPort;
import com.gabriele.spotifyai.domain.generation.PlaylistGenerationHistory;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.GenerationHistoryJpaRepository;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Persistence adapter implementing {@link GenerationHistoryRepositoryPort}.
 */
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class GenerationHistoryRepositoryAdapter implements GenerationHistoryRepositoryPort {

    private final GenerationHistoryJpaRepository generationHistoryJpaRepository;

    @Override
    public List<PlaylistGenerationHistory> findByUserId(UserId userId, int page, int size) {
        // TODO: map entities to domain read models
        return List.of();
    }

    @Override
    public void save(PlaylistGenerationHistory history) {
        // TODO: map domain to entity, persist
    }
}
