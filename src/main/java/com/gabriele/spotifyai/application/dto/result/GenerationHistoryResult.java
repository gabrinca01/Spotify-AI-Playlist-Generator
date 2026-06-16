package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import lombok.Builder;

import java.time.Instant;

/**
 * Result DTO for a single generation history entry.
 *
 * @param requestId     generation request ID
 * @param promptSummary truncated prompt text
 * @param status        generation status
 * @param playlistId    Spotify playlist ID (if completed)
 * @param playlistName  playlist name (if completed)
 * @param trackCount    track count (if completed)
 * @param createdAt     request creation time
 * @param completedAt   completion time
 */
@Builder
public record GenerationHistoryResult(
        String requestId,
        String promptSummary,
        GenerationStatus status,
        String playlistId,
        String playlistName,
        int trackCount,
        Instant createdAt,
        Instant completedAt) {
}
