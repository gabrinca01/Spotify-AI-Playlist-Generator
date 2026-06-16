package com.gabriele.spotifyai.domain.generation;

import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.user.UserId;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

/**
 * Read model summarizing a past playlist generation for user history.
 *
 * <p>Immutable snapshot used by query-side use cases; not an aggregate root.
 */
@Getter
@Builder
public class PlaylistGenerationHistory {

    private final GenerationRequestId requestId;
    private final UserId userId;
    private final String promptSummary;
    private final GenerationStatus status;
    private final PlaylistId playlistId;
    private final String playlistName;
    private final int trackCount;
    private final Instant createdAt;
    private final Instant completedAt;
}
