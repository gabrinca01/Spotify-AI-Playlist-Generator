package com.gabriele.spotifyai.domain.generation;

import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.user.UserId;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

/**
 * Aggregate representing a single playlist generation request.
 *
 * <p>Tracks the full lifecycle from natural language input through
 * AI intent extraction to Spotify playlist creation.
 */
@Getter
@Builder
public class PlaylistGenerationRequest {

    private final GenerationRequestId id;
    private final UserId userId;
    private final String rawPrompt;
    private PlaylistIntent extractedIntent;
    private GenerationStatus status;
    private PlaylistId resultingPlaylistId;
    private String failureReason;
    private final String correlationId;
    private final Instant createdAt;
    private Instant completedAt;

    /**
     * Factory method for initiating a new generation request.
     *
     * @param userId        the requesting user
     * @param rawPrompt     the natural language prompt
     * @param correlationId the request correlation ID for tracing
     * @return a new pending {@link PlaylistGenerationRequest}
     */
    public static PlaylistGenerationRequest initiate(
            UserId userId, String rawPrompt, String correlationId) {
        // TODO: validate rawPrompt length and content
        return PlaylistGenerationRequest.builder()
                .id(GenerationRequestId.generate())
                .userId(userId)
                .rawPrompt(rawPrompt)
                .status(GenerationStatus.PENDING)
                .correlationId(correlationId)
                .createdAt(Instant.now())
                .build();
    }

    /**
     * Records successful AI intent extraction.
     *
     * @param intent the structured intent
     */
    public void recordIntentExtraction(PlaylistIntent intent) {
        // TODO: validate state transition PENDING -> PROCESSING
        this.extractedIntent = intent;
        this.status = GenerationStatus.PROCESSING;
    }

    /**
     * Marks the request as successfully completed.
     *
     * @param playlistId the created Spotify playlist ID
     */
    public void complete(PlaylistId playlistId) {
        // TODO: validate state transition PROCESSING -> COMPLETED
        this.resultingPlaylistId = playlistId;
        this.status = GenerationStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    /**
     * Marks the request as failed.
     *
     * @param reason the failure reason (sanitized, no PII)
     */
    public void fail(String reason) {
        this.status = GenerationStatus.FAILED;
        this.failureReason = reason;
        this.completedAt = Instant.now();
    }
}
