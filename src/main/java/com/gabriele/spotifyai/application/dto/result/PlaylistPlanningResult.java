package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.Track;

import java.util.List;

/**
 * Outcome of bounded AI tool-calling: optional tool-created playlist plus search candidates.
 */
public record PlaylistPlanningResult(
        Playlist playlist,
        List<Track> candidateTracks,
        List<TrackSearchDiagnostic> diagnostics) {

    public PlaylistPlanningResult {
        candidateTracks = candidateTracks == null ? List.of() : List.copyOf(candidateTracks);
        diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
    }

    public boolean playlistCreatedByTools() {
        return playlist != null && playlist.getId() != null;
    }

    public boolean playlistHasTracks() {
        return playlistCreatedByTools()
                && playlist.getTracks() != null
                && !playlist.getTracks().isEmpty();
    }
}
