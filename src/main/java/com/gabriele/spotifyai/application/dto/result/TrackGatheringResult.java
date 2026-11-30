package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.playlist.Track;

import java.util.List;

/**
 * Tracks collected during AI tool-calling (search only in the first iteration).
 */
public record TrackGatheringResult(
        List<Track> tracks,
        List<TrackSearchDiagnostic> diagnostics) {

    public static TrackGatheringResult empty() {
        return new TrackGatheringResult(List.of(), List.of());
    }
}
