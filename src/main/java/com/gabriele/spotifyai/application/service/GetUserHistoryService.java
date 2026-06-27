package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.query.GetUserHistoryQuery;
import com.gabriele.spotifyai.application.dto.result.GenerationHistoryResult;
import com.gabriele.spotifyai.application.port.in.GetUserHistoryUseCase;
import com.gabriele.spotifyai.application.port.out.GenerationHistoryRepositoryPort;
import com.gabriele.spotifyai.domain.generation.PlaylistGenerationHistory;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.config.properties.FeatureFlagProperties;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Application service implementing {@link GetUserHistoryUseCase}.
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetUserHistoryService implements GetUserHistoryUseCase {

    private final GenerationHistoryRepositoryPort generationHistoryRepositoryPort;
    private final FeatureFlagProperties featureFlagProperties;

    @Override
    public List<GenerationHistoryResult> getHistory(GetUserHistoryQuery query) {
        if (!featureFlagProperties.isConversationalHistoryEnabled()) {
            return List.of();
        }
        // TODO: load history, map to result DTOs
        List<PlaylistGenerationHistory> history = generationHistoryRepositoryPort.findByUserId(
                UserId.of(query.userId()), query.page(), query.size());
        return history.stream()
                .map(this::toResult)
                .toList();
    }

    private GenerationHistoryResult toResult(PlaylistGenerationHistory history) {
        // TODO: implement mapping
        return null;
    }
}
