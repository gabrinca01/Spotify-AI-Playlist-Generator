package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.command.CreatePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;

/**
 * Creates a Spotify playlist from a name and track search queries.
 */
public interface CreatePlaylistUseCase {

    /**
     * Creates a playlist on Spotify for the authenticated user.
     *
     * @param command playlist name and track search queries
     * @return created playlist details
     */
    PlaylistGenerationResult create(CreatePlaylistCommand command);
}
