package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.application.port.out.EventPublisherPort;
import com.gabriele.spotifyai.application.port.out.GenerationHistoryRepositoryPort;
import com.gabriele.spotifyai.application.port.out.GenerationRequestRepositoryPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.config.properties.FeatureFlagProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link GeneratePlaylistService}.
 *
 * <p>Mocking strategy: mock all outbound ports, test orchestration logic only.
 * Domain services are real instances where possible.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GeneratePlaylistService")
class GeneratePlaylistServiceTest {

    @Mock private AiClientPort aiClientPort;
    @Mock private SpotifyClientPort spotifyClientPort;
    @Mock private UserRepositoryPort userRepositoryPort;
    @Mock private GenerationRequestRepositoryPort generationRequestRepositoryPort;
    @Mock private GenerationHistoryRepositoryPort generationHistoryRepositoryPort;
    @Mock private EventPublisherPort eventPublisherPort;
    @Mock private AiProperties aiProperties;
    @Mock private FeatureFlagProperties featureFlagProperties;

    private final PlaylistCompositionService compositionService = new PlaylistCompositionService();

    @InjectMocks
    private GeneratePlaylistService generatePlaylistService;

    @Test
    @DisplayName("shouldCreatePlaylistWhenIntentIsValid")
    void shouldCreatePlaylistWhenIntentIsValid() {
        // TODO: arrange mocks, act, assert result and port interactions
    }

    @Test
    @DisplayName("shouldFailWhenSpotifyTokenIsExpired")
    void shouldFailWhenSpotifyTokenIsExpired() {
        // TODO: verify UnauthorizedException when token cannot be refreshed
    }

    @Test
    @DisplayName("shouldFailWhenAiServiceIsUnavailable")
    void shouldFailWhenAiServiceIsUnavailable() {
        // TODO: verify AiServiceException propagation and request marked FAILED
    }

    @Test
    @DisplayName("shouldPublishPlaylistCreatedEventOnSuccess")
    void shouldPublishPlaylistCreatedEventOnSuccess() {
        // TODO: verify eventPublisherPort.publish called with PlaylistCreatedEvent
    }
}
