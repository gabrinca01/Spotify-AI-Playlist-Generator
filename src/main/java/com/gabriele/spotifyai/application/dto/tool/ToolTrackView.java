package com.gabriele.spotifyai.application.dto.tool;

/**
 * Compact track view returned to the LLM after a catalog search.
 *
 * <p>{@code id} is the Spotify URI used later by Java to add tracks — not an HTTP URL.
 */
public record ToolTrackView(
        String id,
        String name,
        String artist,
        String album,
        int durationMs,
        Integer releaseYear) {
}
