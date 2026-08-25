package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyPlaylistObject;
import com.gabriele.spotifyai.shared.exception.SpotifyIntegrationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;

/**
 * Creates playlists via OpenAPI endpoints.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyPlaylistCreator {

    private final RestClient spotifyRestClient;
    private final SpotifyApiErrorHandler spotifyApiErrorHandler;
    private final SpotifyPlaylistItemService playlistItemService;

    /**
     * Creates a playlist on Spotify and populates it with tracks.
     */
    public Playlist create(Playlist playlist, OAuthToken token) {
        try {
            CreatePlaylistRequest request = new CreatePlaylistRequest(
                    playlist.getName(),
                    playlist.getDescription(),
                    false);

            SpotifyPlaylistObject response = spotifyRestClient.post()
                    .uri(SpotifyApiPaths.CREATE_PLAYLIST)
                    .headers(headers -> headers.setBearerAuth(token.accessToken()))
                    .body(request.toBody())
                    .retrieve()
                    .body(SpotifyPlaylistObject.class);

            if (response == null || response.id() == null) {
                throw new SpotifyIntegrationException("Spotify playlist creation returned empty response");
            }

            playlistItemService.addItems(response.id(), playlist.getTracks(), token);

            String spotifyUrl = response.externalUrls() != null
                    ? response.externalUrls().get("spotify")
                    : null;

            log.info("Created Spotify playlist id={} name={}", response.id(), response.name());

            return Playlist.builder()
                    .id(PlaylistId.fromSpotifyId(response.id()))
                    .ownerId(playlist.getOwnerId())
                    .name(response.name())
                    .description(playlist.getDescription())
                    .spotifyUrl(spotifyUrl)
                    .tracks(new ArrayList<>(playlist.getTracks()))
                    .createdAt(playlist.getCreatedAt() != null ? playlist.getCreatedAt() : Instant.now())
                    .updatedAt(Instant.now())
                    .build();
        } catch (RestClientResponseException ex) {
            throw spotifyApiErrorHandler.handle(ex);
        }
    }

    private record CreatePlaylistRequest(String name, String description, boolean isPublic) {
        Map<String, Object> toBody() {
            return Map.of(
                    "name", name,
                    "description", description != null ? description : "",
                    "public", isPublic);
        }
    }
}
