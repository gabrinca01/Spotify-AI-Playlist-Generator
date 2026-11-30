package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.result.TrackSearchDiagnostic;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.AiServiceException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Request-scoped execution state for AI tools.
 *
 * <p>The OAuth token and user identity are supplied by the application, never by the LLM.
 * Playlist IDs created during this request are stored here so {@code add_tracks_to_playlist}
 * does not rely on conversation text, and cannot target another user's playlist.
 */
public final class AiToolExecutionContext {

    private final OAuthToken token;
    private final UserId ownerId;
    private final String correlationId;
    private final int maxIterations;
    private int iterations;
    private final List<Track> collectedTracks = new ArrayList<>();
    private final List<TrackSearchDiagnostic> diagnostics = new ArrayList<>();
    private Playlist createdPlaylist;
    private final List<Track> addedTracks = new ArrayList<>();
    private final Set<String> addedTrackUris = new LinkedHashSet<>();

    public AiToolExecutionContext(OAuthToken token, String correlationId, int maxIterations) {
        this(token, null, correlationId, maxIterations);
    }

    public AiToolExecutionContext(OAuthToken token, UserId ownerId, String correlationId, int maxIterations) {
        this.token = Objects.requireNonNull(token, "OAuth token is required");
        this.ownerId = ownerId;
        this.correlationId = correlationId;
        this.maxIterations = Math.max(1, maxIterations);
    }

    public OAuthToken token() {
        return token;
    }

    public UserId ownerId() {
        return ownerId;
    }

    public String correlationId() {
        return correlationId;
    }

    /**
     * Increments the tool-call counter and rejects unbounded loops.
     */
    public void beginToolCall(String toolName) {
        iterations++;
        if (iterations > maxIterations) {
            throw new AiServiceException(
                    "Maximum tool-call iterations exceeded (%d) while invoking '%s'"
                            .formatted(maxIterations, toolName));
        }
    }

    public int maxIterations() {
        return maxIterations;
    }

    public int iterations() {
        return iterations;
    }

    public void recordTracks(List<Track> tracks) {
        if (tracks != null && !tracks.isEmpty()) {
            collectedTracks.addAll(tracks);
        }
    }

    public void recordDiagnostic(TrackSearchDiagnostic diagnostic) {
        if (diagnostic != null) {
            diagnostics.add(diagnostic);
        }
    }

    public List<Track> collectedTracks() {
        return List.copyOf(collectedTracks);
    }

    public List<TrackSearchDiagnostic> diagnostics() {
        return List.copyOf(diagnostics);
    }

    public void rememberCreatedPlaylist(Playlist playlist) {
        this.createdPlaylist = playlist;
    }

    public Playlist createdPlaylist() {
        return createdPlaylist;
    }

    public boolean playlistCreatedInSession(String playlistId) {
        if (createdPlaylist == null || createdPlaylist.getId() == null || playlistId == null) {
            return false;
        }
        return createdPlaylist.getId().value().equals(playlistId.trim());
    }

    public boolean alreadyAdded(String trackUri) {
        return addedTrackUris.contains(trackUri);
    }

    public void recordAddedTracks(List<Track> tracks) {
        if (tracks == null || tracks.isEmpty()) {
            return;
        }
        for (Track track : tracks) {
            if (track == null || track.getId() == null) {
                continue;
            }
            if (addedTrackUris.add(track.getId().value())) {
                addedTracks.add(track);
            }
        }
        if (createdPlaylist != null) {
            createdPlaylist = Playlist.builder()
                    .id(createdPlaylist.getId())
                    .ownerId(createdPlaylist.getOwnerId())
                    .name(createdPlaylist.getName())
                    .description(createdPlaylist.getDescription())
                    .spotifyUrl(createdPlaylist.getSpotifyUrl())
                    .tracks(new ArrayList<>(addedTracks))
                    .createdAt(createdPlaylist.getCreatedAt())
                    .updatedAt(createdPlaylist.getUpdatedAt())
                    .build();
        }
    }

    public Track findCollectedTrack(String trackUri) {
        for (Track track : collectedTracks) {
            if (track.getId() != null && trackUri.equals(track.getId().value())) {
                return track;
            }
        }
        return null;
    }
}
