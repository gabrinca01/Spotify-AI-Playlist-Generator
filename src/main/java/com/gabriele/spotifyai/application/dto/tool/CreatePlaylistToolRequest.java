package com.gabriele.spotifyai.application.dto.tool;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Untrusted LLM arguments for {@code create_spotify_playlist}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CreatePlaylistToolRequest(
        String name,
        String description) {
}
