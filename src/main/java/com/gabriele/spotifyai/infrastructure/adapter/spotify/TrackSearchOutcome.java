package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.Track;

import java.util.List;

/**
 * Result of a Spotify track search including ranked candidates for diagnostics.
 */
public record TrackSearchOutcome(
        String inputQuery,
        String spotifyQuery,
        List<Track> candidates,
        Track selected) {
}
