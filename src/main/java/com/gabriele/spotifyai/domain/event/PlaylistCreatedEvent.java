package com.gabriele.spotifyai.domain.event;

import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.user.UserId;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain event emitted when a playlist is successfully created.
 *
 * <p>Consumed by audit trail and analytics adapters.
 *
 * @param eventId      unique event identifier
 * @param occurredAt   event timestamp
 * @param aggregateId  playlist aggregate ID
 * @param userId       owning user
 * @param playlistId   Spotify playlist ID
 * @param playlistName the playlist name
 * @param trackCount   number of tracks added
 * @param correlationId request correlation ID
 */
public record PlaylistCreatedEvent(
        UUID eventId,
        Instant occurredAt,
        String aggregateId,
        UserId userId,
        PlaylistId playlistId,
        String playlistName,
        int trackCount,
        String correlationId) implements DomainEvent {

    /**
     * Factory method for creating a playlist created event.
     */
    public static PlaylistCreatedEvent of(
            UserId userId,
            PlaylistId playlistId,
            String playlistName,
            int trackCount,
            String correlationId) {
        return new PlaylistCreatedEvent(
                UUID.randomUUID(),
                Instant.now(),
                playlistId.value(),
                userId,
                playlistId,
                playlistName,
                trackCount,
                correlationId);
    }
}
