package com.gabriele.spotifyai.application.search;

import com.gabriele.spotifyai.application.dto.result.TrackSearchDiagnostic;
import com.gabriele.spotifyai.domain.playlist.Track;

import java.util.List;

/**
 * Outcome of Java-owned catalog search execution.
 */
public record SearchExecutionResult(
        List<Track> candidateTracks,
        List<TrackSearchDiagnostic> diagnostics,
        SearchCoverage coverage) {

    public SearchExecutionResult {
        candidateTracks = candidateTracks == null ? List.of() : List.copyOf(candidateTracks);
        diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
    }
}
