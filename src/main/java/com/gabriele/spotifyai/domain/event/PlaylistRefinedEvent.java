package com.gabriele.spotifyai.domain.event;

import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.user.UserId;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain event emitted when a playlist is refined via conversational prompt.
 *
 * @param eventId           unique event identifier
 * @param occurredAt        event timestamp
 * @param aggregateId       playlist aggregate ID
 * @param userId            owning user
 * @param playlistId        Spotify playlist ID
 * @param refinementPrompt  the refinement prompt (truncated for audit)
 * @param previousTrackCount track count before refinement
 * @param newTrackCount     track count after refinement
 * @param correlationId     request correlation ID
 */
public record PlaylistRefinedEvent(
        UUID eventId,
        Instant occurredAt,
        String aggregateId,
        UserId userId,
        PlaylistId playlistId,
        String refinementPrompt,
        int previousTrackCount,
        int newTrackCount,
        String correlationId) implements DomainEvent {

    /**
     * Factory method for creating a playlist refined event.
     */
    public static PlaylistRefinedEvent of(
            UserId userId,
            PlaylistId playlistId,
            String refinementPrompt,
            int previousTrackCount,
            int newTrackCount,
            String correlationId) {
        return new PlaylistRefinedEvent(
                UUID.randomUUID(),
                Instant.now(),
                playlistId.value(),
                userId,
                playlistId,
                refinementPrompt,
                previousTrackCount,
                newTrackCount,
                correlationId);
    }
}
