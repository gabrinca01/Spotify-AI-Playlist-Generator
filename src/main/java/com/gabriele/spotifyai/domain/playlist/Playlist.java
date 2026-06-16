package com.gabriele.spotifyai.domain.playlist;

import com.gabriele.spotifyai.domain.user.UserId;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Playlist aggregate root.
 *
 * <p>Encapsulates playlist lifecycle: creation, track management, and refinement.
 * External Spotify state is mirrored here for domain consistency.
 */
@Getter
@Builder
public class Playlist {

    private final PlaylistId id;
    private final UserId ownerId;
    private String name;
    private String description;
    private String spotifyUrl;
    private final List<Track> tracks;
    private final Instant createdAt;
    private Instant updatedAt;

    /**
     * Factory method for creating a new playlist from intent and matched tracks.
     *
     * @param ownerId the owning user
     * @param intent  the structured playlist intent
     * @param tracks  the matched tracks
     * @return a new {@link Playlist}
     */
    public static Playlist create(UserId ownerId, PlaylistIntent intent, List<Track> tracks) {
        intent.validate();
        // TODO: generate internal ID, validate track count against intent.maxTracks
        return Playlist.builder()
                .ownerId(ownerId)
                .name(intent.getTitle())
                .description(intent.getDescription())
                .tracks(new ArrayList<>(tracks))
                .createdAt(Instant.now())
                .build();
    }

    /**
     * Replaces tracks during a refinement operation.
     *
     * @param newTracks the updated track list
     */
    public void refine(List<Track> newTracks) {
        // TODO: validate ownership, emit PlaylistRefinedEvent
        this.tracks.clear();
        this.tracks.addAll(newTracks);
        this.updatedAt = Instant.now();
    }

    /**
     * Returns an unmodifiable view of tracks.
     *
     * @return track list
     */
    public List<Track> getTracks() {
        return Collections.unmodifiableList(tracks);
    }

    /**
     * Calculates total playlist duration in minutes.
     *
     * @return total duration
     */
    public double totalDurationMinutes() {
        return tracks.stream().mapToDouble(Track::durationMinutes).sum();
    }
}
