package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.RefinePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;
import com.gabriele.spotifyai.application.port.in.RefinePlaylistUseCase;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.application.port.out.EventPublisherPort;
import com.gabriele.spotifyai.application.port.out.GenerationRequestRepositoryPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.config.properties.FeatureFlagProperties;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service implementing {@link RefinePlaylistUseCase}.
 *
 * <p>Handles conversational playlist refinement by re-extracting intent
 * from follow-up prompts and updating the Spotify playlist.
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
@Transactional
public class RefinePlaylistService implements RefinePlaylistUseCase {

    private final AiClientPort aiClientPort;
    private final SpotifyClientPort spotifyClientPort;
    private final UserRepositoryPort userRepositoryPort;
    private final GenerationRequestRepositoryPort generationRequestRepositoryPort;
    private final EventPublisherPort eventPublisherPort;
    private final PlaylistCompositionService playlistCompositionService;
    private final AiProperties aiProperties;
    private final FeatureFlagProperties featureFlagProperties;

    @Override
    public PlaylistGenerationResult refine(RefinePlaylistCommand command) {
        if (!featureFlagProperties.isAiRefinementEnabled()) {
            throw new ValidationException("AI refinement is currently disabled");
        }
        log.info("Refining playlist={} for user={}, correlationId={}",
                command.playlistId(), command.userId(), command.correlationId());
        // TODO: implement refinement orchestration
        // 1. Load user, validate ownership of playlist
        // 2. Load existing playlist context
        // 3. Call aiClientPort.extractRefinementIntent(context, prompt, version)
        // 4. Merge intent, re-search/re-filter tracks
        // 5. Update playlist via spotifyClientPort.updatePlaylist(...)
        // 6. Publish PlaylistRefinedEvent
        return null;
    }
}
