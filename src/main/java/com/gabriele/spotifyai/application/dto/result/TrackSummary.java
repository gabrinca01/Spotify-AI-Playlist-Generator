package com.gabriele.spotifyai.application.dto.result;

import lombok.Builder;

/**
 * Lightweight track summary for API responses.
 *
 * @param id       Spotify track ID
 * @param name     track name
 * @param artist   primary artist
 * @param album    album name
 * @param durationMs duration in milliseconds
 */
@Builder
public record TrackSummary(
        String id,
        String name,
        String artist,
        String album,
        int durationMs) {
}
