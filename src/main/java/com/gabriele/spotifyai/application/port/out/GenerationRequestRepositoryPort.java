package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.generation.GenerationRequestId;
import com.gabriele.spotifyai.domain.generation.PlaylistGenerationRequest;
import com.gabriele.spotifyai.domain.user.UserId;

import java.util.Optional;

/**
 * Outbound port for generation request persistence.
 */
public interface GenerationRequestRepositoryPort {

    /**
     * Saves a generation request.
     *
     * @param request the request to persist
     * @return the saved request
     */
    PlaylistGenerationRequest save(PlaylistGenerationRequest request);

    /**
     * Finds a generation request by ID.
     *
     * @param requestId the request ID
     * @return optional request
     */
    Optional<PlaylistGenerationRequest> findById(GenerationRequestId requestId);

    /**
     * Finds the latest generation request for a playlist refinement.
     *
     * @param userId     the user ID
     * @param playlistId the Spotify playlist ID
     * @return optional request
     */
    Optional<PlaylistGenerationRequest> findLatestByUserAndPlaylist(
            UserId userId, String playlistId);
}
