package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;

/**
 * Searches Spotify catalog via {@code GET /search} per OpenAPI schema.
 *
 * <p>Required query params: {@code q}, {@code type} (use {@code track}).
 * Optional: {@code limit} (max 10), {@code offset} (max 1000).
 *
 * <p>Builds field filters from intent: {@code genre}, {@code artist}, {@code year} ranges.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class SpotifyTrackSearcher {

    private static final int SEARCH_LIMIT_MAX = 10;

    private final RestClient spotifyRestClient;

    /**
     * Executes Spotify search API calls based on structured intent.
     *
     * @param intent the playlist intent
     * @param token  valid OAuth token
     * @return matching tracks mapped to domain {@link Track}
     */
    public List<Track> search(PlaylistIntent intent, OAuthToken token) {
        String query = buildSearchQuery(intent);
        // TODO: GET SpotifyApiPaths.SEARCH with Authorization Bearer
        // UriComponentsBuilder: q=..., type=track, limit=10, offset=0
        // Paginate with offset until enough candidates collected
        // Map SearchItems response tracks[] to domain Track (do not persist catalog data)
        log.debug("Spotify search query built: {}", query);
        return List.of();
    }

    /**
     * Builds a Spotify search query string using documented field filters.
     */
    String buildSearchQuery(PlaylistIntent intent) {
        var builder = new StringBuilder();
        if (!intent.getGenres().isEmpty()) {
            builder.append("genre:").append(String.join(" ", intent.getGenres()));
        }
        if (!intent.getArtists().isEmpty()) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append("artist:").append(intent.getArtists().getFirst());
        }
        if (intent.getYearRange() != null) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append("year:").append(intent.getYearRange().startYear())
                    .append('-').append(intent.getYearRange().endYear());
        }
        // TODO: append mood keywords as free-text if no structured filter applies
        return builder.toString().trim();
    }

    private String buildSearchUri(String query, int limit, int offset) {
        return UriComponentsBuilder.fromPath(SpotifyApiPaths.SEARCH)
                .queryParam("q", query)
                .queryParam("type", "track")
                .queryParam("limit", Math.min(limit, SEARCH_LIMIT_MAX))
                .queryParam("offset", offset)
                .build()
                .toUriString();
    }
}
