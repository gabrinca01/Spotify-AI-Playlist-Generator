package com.gabriele.spotifyai.application.dto.command;

import lombok.Builder;

import java.util.List;

/**
 * Command to append tracks to an existing Spotify playlist.
 */
@Builder
public record AddTracksToPlaylistCommand(
        String playlistId,
        List<String> trackQueries) {
}
