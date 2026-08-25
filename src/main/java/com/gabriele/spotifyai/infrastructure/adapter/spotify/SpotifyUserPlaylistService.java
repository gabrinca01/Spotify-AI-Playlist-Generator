package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyPlaylistDetailsObject;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyUserPlaylistsResponse;
import com.gabriele.spotifyai.shared.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads playlist metadata from Spotify for listing and validation.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyUserPlaylistService {

    private static final int PAGE_LIMIT = 50;

    private final RestClient spotifyRestClient;
    private final SpotifyApiErrorHandler spotifyApiErrorHandler;

    /**
     * Lists playlists for the current Spotify user.
     */
    public List<UserPlaylistSummary> listCurrentUserPlaylists(OAuthToken token) {
        try {
            String uri = UriComponentsBuilder.fromPath(SpotifyApiPaths.CURRENT_USER_PLAYLISTS)
                    .queryParam("limit", PAGE_LIMIT)
                    .queryParam("offset", 0)
                    .build()
                    .toUriString();

            log.info("Fetching Spotify user playlists: uri={}", uri);

            SpotifyUserPlaylistsResponse response = spotifyRestClient.get()
                    .uri(uri)
                    .headers(headers -> headers.setBearerAuth(token.accessToken()))
                    .retrieve()
                    .body(SpotifyUserPlaylistsResponse.class);

            if (response == null || response.items() == null) {
                return List.of();
            }

            List<UserPlaylistSummary> playlists = new ArrayList<>();
            for (SpotifyUserPlaylistsResponse.SpotifyPlaylistSummaryObject item : response.items()) {
                if (item == null || item.id() == null) {
                    continue;
                }
                String url = item.externalUrls() != null ? item.externalUrls().get("spotify") : null;
                int trackCount = item.resolveTrackCount();
                playlists.add(UserPlaylistSummary.builder()
                        .id(item.id())
                        .name(item.name())
                        .spotifyUrl(url)
                        .trackCount(trackCount)
                        .build());
                log.info("Spotify playlist: id={} name='{}' trackCount={} (items={}, tracks={})",
                        item.id(),
                        item.name(),
                        trackCount,
                        item.items() != null ? item.items().total() : null,
                        item.tracks() != null ? item.tracks().total() : null);
            }
            return playlists;
        } catch (RestClientResponseException ex) {
            throw spotifyApiErrorHandler.handle(ex);
        }
    }

    /**
     * Loads one playlist by ID to validate the target before adding tracks.
     */
    public UserPlaylistSummary getPlaylist(String playlistId, OAuthToken token) {
        try {
            SpotifyPlaylistDetailsObject response = spotifyRestClient.get()
                    .uri(SpotifyApiPaths.playlist(playlistId))
                    .headers(headers -> headers.setBearerAuth(token.accessToken()))
                    .retrieve()
                    .body(SpotifyPlaylistDetailsObject.class);

            if (response == null || response.id() == null) {
                throw new ResourceNotFoundException("Playlist", playlistId);
            }

            String url = response.externalUrls() != null ? response.externalUrls().get("spotify") : null;
            int trackCount = response.resolveTrackCount();
            log.info("Spotify playlist details: id={} name='{}' trackCount={} (items={}, tracks={})",
                    response.id(),
                    response.name(),
                    trackCount,
                    response.items() != null ? response.items().total() : null,
                    response.tracks() != null ? response.tracks().total() : null);
            return UserPlaylistSummary.builder()
                    .id(response.id())
                    .name(response.name())
                    .spotifyUrl(url)
                    .trackCount(trackCount)
                    .build();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                throw new ResourceNotFoundException("Playlist", playlistId);
            }
            throw spotifyApiErrorHandler.handle(ex);
        }
    }
}
