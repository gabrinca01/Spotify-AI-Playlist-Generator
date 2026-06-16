package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.GenerationHistoryRepositoryPort;
import com.gabriele.spotifyai.domain.generation.PlaylistGenerationHistory;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.GenerationHistoryJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Persistence adapter implementing {@link GenerationHistoryRepositoryPort}.
 */
@Component
@RequiredArgsConstructor
public class GenerationHistoryRepositoryAdapter implements GenerationHistoryRepositoryPort {

    private final GenerationHistoryJpaRepository generationHistoryJpaRepository;

    @Override
    public List<PlaylistGenerationHistory> findByUserId(UserId userId, int page, int size) {
        // TODO: map entities to domain read models
        return generationHistoryJpaRepository
                .findByUserIdOrderByCreatedAtDesc(
                        UUID.fromString(userId.value().value().toString()),
                        PageRequest.of(page, size))
                .stream()
                .map(entity -> null)
                .toList();
    }

    @Override
    public void save(PlaylistGenerationHistory history) {
        // TODO: map domain to entity, persist
    }
}
