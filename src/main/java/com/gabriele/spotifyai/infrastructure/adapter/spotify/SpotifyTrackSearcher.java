package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.infrastructure.config.properties.SpotifyProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

/**
 * Searches Spotify catalog for tracks matching a structured intent.
 *
 * <p>Builds Spotify search queries from intent fields:
 * genre filters, artist names, year ranges, and keyword combinations.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyTrackSearcher {

    private final RestClient spotifyRestClient;
    private final SpotifyProperties spotifyProperties;

    /**
     * Executes Spotify search API calls based on structured intent.
     *
     * @param intent the playlist intent
     * @param token  valid OAuth token
     * @return matching tracks
     */
    public List<Track> search(PlaylistIntent intent, OAuthToken token) {
        // TODO: build search query from intent (genre, artist, year)
        // TODO: GET /v1/search?type=track&q=...&limit=50
        // TODO: map Spotify track response to domain Track objects
        // TODO: paginate if more results needed
        return List.of();
    }
}
