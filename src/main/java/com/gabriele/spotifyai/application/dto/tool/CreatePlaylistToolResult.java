package com.gabriele.spotifyai.application.dto.tool;

/**
 * Compact result of {@code create_spotify_playlist}.
 */
public record CreatePlaylistToolResult(
        String playlistId,
        String playlistUrl,
        String name) {
}
