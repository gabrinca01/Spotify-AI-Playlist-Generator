package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.playlist.Track;

import java.util.List;

/**
 * Result of a free-text Spotify track search including ranked candidates for diagnostics.
 *
 * <p>Lives in the application layer so use cases do not depend on infrastructure DTOs.
 */
public record TrackSearchOutcome(
        String inputQuery,
        String spotifyQuery,
        List<Track> candidates,
        Track selected) {

    public TrackSearchOutcome {
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
    }
}
