package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolRequest;
import com.gabriele.spotifyai.application.dto.tool.CreatePlaylistToolResult;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;

/**
 * Application tool: create an empty Spotify playlist for the authenticated user.
 *
 * <p><strong>When to use:</strong> enough candidate tracks have been gathered and a
 * playlist does not yet exist for this request.
 *
 * <p><strong>When not to use:</strong> searching the catalog, adding tracks, or
 * supplying a Spotify user id / token / URL.
 *
 * <p>The authenticated user is taken from {@link AiToolExecutionContext}, never from
 * tool arguments. At most one playlist may be created per request.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class CreateSpotifyPlaylistTool implements AiTool {

    public static final String NAME = "create_spotify_playlist";

    public static final String DESCRIPTION = """
            Create a new empty Spotify playlist for the currently authenticated user. \
            Use this only after search_spotify_tracks has returned enough candidate tracks \
            and a playlist does not yet exist. \
            Provide a short name and optional description. \
            Do NOT pass user ids, OAuth tokens, URLs, or HTTP paths. \
            After this succeeds, call add_tracks_to_playlist with the returned playlistId.""";

    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_DESCRIPTION_LENGTH = 300;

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
        return CreatePlaylistToolRequest.class;
    }

    @Override
    public Object execute(Object arguments, AiToolExecutionContext context) {
        CreatePlaylistToolRequest request = (CreatePlaylistToolRequest) arguments;
        if (request == null) {
            throw new ValidationException("tool", "create_spotify_playlist requires arguments");
        }
        if (context.ownerId() == null) {
            throw new UnauthorizedException("Authenticated user is required to create a playlist");
        }
        if (context.createdPlaylist() != null) {
            throw new ValidationException(
                    "create_spotify_playlist",
                    "A playlist was already created for this request; add tracks instead");
        }

        String name = requireName(request.name());
        String description = optionalDescription(request.description());

        Playlist toCreate = Playlist.builder()
                .ownerId(context.ownerId())
                .name(name)
                .description(description)
                .tracks(new ArrayList<>())
                .createdAt(Instant.now())
                .build();

        Playlist created = spotifyClientPort.createPlaylist(toCreate, context.token());
        if (created == null || created.getId() == null || created.getId().value() == null) {
            throw new ValidationException("create_spotify_playlist", "Playlist creation returned no id");
        }
        context.rememberCreatedPlaylist(created);
        log.info(
                "create_spotify_playlist succeeded: playlistId={}, correlationId={}",
                created.getId().value(),
                context.correlationId());
        return new CreatePlaylistToolResult(
                created.getId().value(),
                created.getSpotifyUrl(),
                created.getName() != null ? created.getName() : name);
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ValidationException("name", "Playlist name is required");
        }
        String name = raw.trim();
        rejectUrl(name, "name");
        if (name.length() > MAX_NAME_LENGTH) {
            throw new ValidationException(
                    "name",
                    "Playlist name must be at most %d characters".formatted(MAX_NAME_LENGTH));
        }
        return name;
    }

    private static String optionalDescription(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String description = raw.trim();
        rejectUrl(description, "description");
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new ValidationException(
                    "description",
                    "Playlist description must be at most %d characters".formatted(MAX_DESCRIPTION_LENGTH));
        }
        return description;
    }

    private static void rejectUrl(String value, String field) {
        String lower = value.toLowerCase();
        if (lower.contains("://") || lower.contains("/v1/") || lower.contains("api.spotify.com")) {
            throw new ValidationException(field, "Must not contain URLs or API paths");
        }
    }
}
