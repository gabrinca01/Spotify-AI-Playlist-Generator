package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * Result DTO returned after playlist generation or refinement.
 *
 * @param requestId     generation request ID
 * @param playlistId    Spotify playlist ID
 * @param playlistName  playlist name
 * @param playlistUrl   Spotify playlist URL
 * @param trackCount    number of tracks
 * @param status        generation status
 * @param tracks        track summaries
 * @param completedAt   completion timestamp
 */
@Builder
public record PlaylistGenerationResult(
        String requestId,
        String playlistId,
        String playlistName,
        String playlistUrl,
        int trackCount,
        GenerationStatus status,
        List<TrackSummary> tracks,
        List<TrackSearchDiagnostic> searchDiagnostics,
        String extractedTitle,
        List<String> extractedArtists,
        Integer requestedTrackCount,
        ExtractedIntentSummary extractedIntent,
        Instant completedAt) {
}
