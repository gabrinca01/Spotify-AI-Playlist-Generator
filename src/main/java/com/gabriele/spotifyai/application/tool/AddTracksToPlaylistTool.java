package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.application.dto.tool.AddTracksToolRequest;
import com.gabriele.spotifyai.application.dto.tool.AddTracksToolResult;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.ResourceNotFoundException;
import com.gabriele.spotifyai.shared.exception.SpotifyApiException;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Application tool: append selected Spotify tracks to the playlist created in this request.
 *
 * <p><strong>When to use:</strong> after {@code create_spotify_playlist} has returned a
 * playlistId and the model has chosen final track IDs from search candidates.
 *
 * <p><strong>When not to use:</strong> before a playlist exists, against another user's
 * playlist, or with URLs / user ids / tokens.
 *
 * <p>The playlist ID is trusted only if it matches {@link AiToolExecutionContext}'s
 * session playlist (not conversation text). Accessibility is then confirmed via Spotify.
 *
 * <p>Idempotency: repeating the same track IDs in this request skips URIs already added
 * in the session and does not call Spotify for those IDs.
 *
 * <p>Trust boundary: only track IDs returned by {@code search_spotify_tracks} in this
 * orchestration session may be added. Syntactically valid but unseen IDs are rejected.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class AddTracksToPlaylistTool implements AiTool {

    public static final String NAME = "add_tracks_to_playlist";

    public static final String DESCRIPTION = """
            Add selected Spotify track IDs to the playlist created in this request. \
            Use this only after create_spotify_playlist has succeeded. \
            Pass the playlistId from that tool result and track IDs from search_spotify_tracks results. \
            Do NOT pass user ids, OAuth tokens, URLs, or HTTP paths. \
            Do NOT invent playlist IDs or target playlists that were not just created.""";

    static final int MAX_TRACKS_PER_INVOCATION = 30;
    static final int MAX_TRACK_ID_CHARS = 64;
    static final int MAX_PAYLOAD_CHARS = 2_000;

    private final SpotifyClientPort spotifyClientPort;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return DESCRIPTION;
    }

    @Override
    public Class<?> inputType() {
        return AddTracksToolRequest.class;
    }

    @Override
    public Object execute(Object arguments, AiToolExecutionContext context) {
        AddTracksToolRequest request = (AddTracksToolRequest) arguments;
        if (request == null) {
            throw new ValidationException("tool", "add_tracks_to_playlist requires arguments");
        }

        String playlistId = requirePlaylistId(request.playlistId());
        List<String> rawIds = request.trackIds();
        if (rawIds == null || rawIds.isEmpty()) {
            throw new ValidationException("trackIds", "At least one track id is required");
        }
        if (rawIds.size() > MAX_TRACKS_PER_INVOCATION) {
            throw new ValidationException(
                    "trackIds",
                    "At most %d tracks can be added per invocation".formatted(MAX_TRACKS_PER_INVOCATION));
        }
        rejectOversizedPayload(rawIds);

        assertSessionPlaylist(playlistId, context);
        ParsedTracks parsed = parseTrackIds(rawIds, context);
        confirmAccessible(playlistId, context);

        if (parsed.toAdd().isEmpty()) {
            log.info(
                    "add_tracks_to_playlist skipped all duplicates: playlistId={}, skipped={}, correlationId={}",
                    playlistId, parsed.skippedDuplicates(), context.correlationId());
            return new AddTracksToolResult(playlistId, 0, parsed.skippedDuplicates());
        }

        spotifyClientPort.addTracks(playlistId, parsed.toAdd(), context.token());
        context.recordAddedTracks(parsed.toAdd());
        log.info(
                "add_tracks_to_playlist succeeded: playlistId={}, added={}, skippedDuplicates={}, correlationId={}",
                playlistId, parsed.toAdd().size(), parsed.skippedDuplicates(), context.correlationId());
        return new AddTracksToolResult(playlistId, parsed.toAdd().size(), parsed.skippedDuplicates());
    }

    private static String requirePlaylistId(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ValidationException("playlistId", "Playlist id is required");
        }
        String playlistId = raw.trim();
        String lower = playlistId.toLowerCase();
        if (lower.contains("://") || lower.contains("/v1/") || lower.contains("api.spotify.com")
                || lower.startsWith("spotify:")) {
            throw new ValidationException("playlistId", "Playlist id must not be a URL or URI");
        }
        if (playlistId.length() > 128) {
            throw new ValidationException("playlistId", "Playlist id is too long");
        }
        return playlistId;
    }

    private static void assertSessionPlaylist(String playlistId, AiToolExecutionContext context) {
        if (context.createdPlaylist() == null) {
            throw new ValidationException(
                    "playlistId",
                    "A playlist must be created before tracks can be added");
        }
        if (!context.playlistCreatedInSession(playlistId)) {
            throw new UnauthorizedException(
                    "Playlist is not accessible for this request; only the playlist created in this workflow may be modified");
        }
    }

    private void confirmAccessible(String playlistId, AiToolExecutionContext context) {
        try {
            UserPlaylistSummary summary = spotifyClientPort.getPlaylist(playlistId, context.token());
            if (summary == null || summary.id() == null) {
                throw new UnauthorizedException("Playlist is not accessible for the authenticated user");
            }
        } catch (ResourceNotFoundException ex) {
            throw new UnauthorizedException("Playlist is not accessible for the authenticated user");
        } catch (SpotifyApiException ex) {
            if (ex.getHttpStatus() == 401) {
                throw ex;
            }
            if (ex.getHttpStatus() == 403 || ex.getHttpStatus() == 404) {
                throw new UnauthorizedException("Playlist is not accessible for the authenticated user");
            }
            throw ex;
        }
    }

    private static void rejectOversizedPayload(List<String> rawIds) {
        int totalChars = 0;
        for (String raw : rawIds) {
            if (raw != null) {
                if (raw.length() > MAX_TRACK_ID_CHARS) {
                    throw new ValidationException("trackIds", "A track id exceeds the maximum allowed length");
                }
                totalChars += raw.length();
            }
        }
        if (totalChars > MAX_PAYLOAD_CHARS) {
            throw new ValidationException("trackIds", "Track id payload is too large");
        }
    }

    private static ParsedTracks parseTrackIds(List<String> rawIds, AiToolExecutionContext context) {
        Set<String> seenInRequest = new LinkedHashSet<>();
        List<Track> toAdd = new ArrayList<>();
        int skippedDuplicates = 0;

        for (String raw : rawIds) {
            TrackId trackId;
            try {
                trackId = TrackId.parseUntrusted(raw);
            } catch (IllegalArgumentException ex) {
                throw new ValidationException("trackIds", ex.getMessage());
            }
            String uri = trackId.value();
            if (!seenInRequest.add(uri) || context.alreadyAdded(uri)) {
                skippedDuplicates++;
                continue;
            }
            Track collected = context.findCollectedTrack(uri);
            if (collected == null) {
                throw new ValidationException(
                        "trackIds",
                        "Track id is not among candidates returned by search_spotify_tracks in this request");
            }
            toAdd.add(collected);
        }
        return new ParsedTracks(toAdd, skippedDuplicates);
    }

    private record ParsedTracks(List<Track> toAdd, int skippedDuplicates) {
    }
}
