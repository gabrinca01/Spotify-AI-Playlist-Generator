package com.gabriele.spotifyai.application.dto.tool;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Untrusted LLM arguments for {@code add_tracks_to_playlist}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AddTracksToolRequest(
        String playlistId,
        List<String> trackIds) {
}
