package com.gabriele.spotifyai.application.dto.tool;

/**
 * Compact candidate presented to the AI for ranking/selection.
 *
 * <p>Field rationale:
 * <ul>
 *   <li>{@code id} — exact Spotify URI the model must copy; never a URL</li>
 *   <li>{@code name}/{@code artist}/{@code album} — relevance vs the user request</li>
 *   <li>{@code durationMs} — avoid stuffing the playlist with outliers when duration matters</li>
 *   <li>{@code releaseYear} — era / yearRange matching</li>
 * </ul>
 *
 * <p>Popularity and explicit flags are omitted until the Spotify mapper exposes them —
 * they are not required for a correct trust boundary.
 */
public record CandidateTrackView(
        String id,
        String name,
        String artist,
        String album,
        int durationMs,
        Integer releaseYear) {

    public static CandidateTrackView from(ToolTrackView view) {
        return new CandidateTrackView(
                view.id(), view.name(), view.artist(), view.album(), view.durationMs(), view.releaseYear());
    }
}
