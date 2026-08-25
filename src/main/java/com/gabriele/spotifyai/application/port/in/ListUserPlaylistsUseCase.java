package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;

import java.util.List;

/**
 * Lists the authenticated user's Spotify playlists.
 */
public interface ListUserPlaylistsUseCase {

    /**
     * Returns playlists owned by or visible to the current user.
     */
    List<UserPlaylistSummary> listCurrentUserPlaylists();
}
