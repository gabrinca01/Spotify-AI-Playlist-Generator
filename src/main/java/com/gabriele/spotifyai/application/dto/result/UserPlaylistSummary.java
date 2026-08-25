package com.gabriele.spotifyai.application.dto.result;

import lombok.Builder;

/**
 * Summary of a Spotify playlist for listing and selection in the UI.
 */
@Builder
public record UserPlaylistSummary(
        String id,
        String name,
        String spotifyUrl,
        int trackCount) {
}
