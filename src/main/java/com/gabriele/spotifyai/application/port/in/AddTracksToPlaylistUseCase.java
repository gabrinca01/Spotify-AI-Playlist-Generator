package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.command.AddTracksToPlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;

/**
 * Appends searched tracks to an existing Spotify playlist.
 */
public interface AddTracksToPlaylistUseCase {

    /**
     * Searches for tracks and adds them to the given playlist.
     *
     * @param command playlist ID and track search queries
     * @return playlist mutation result with search diagnostics
     */
    PlaylistGenerationResult addTracks(AddTracksToPlaylistCommand command);
}
