package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifySearchResponse;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyTrackObject;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.mapper.SpotifyTrackMapper;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Searches Spotify catalog via {@code GET /search} per OpenAPI schema.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyTrackSearcher {

    private static final int SEARCH_LIMIT_MAX = 10;

    private final RestClient spotifyRestClient;
    private final SpotifyApiErrorHandler spotifyApiErrorHandler;
    private final SpotifyTrackMapper spotifyTrackMapper;

    /**
     * Executes Spotify search API calls based on structured intent.
     */
    public List<Track> search(PlaylistIntent intent, OAuthToken token) {
        String query = buildSearchQuery(intent);
        if (query.isBlank()) {
            return List.of();
        }
        return searchByQuery(query, token, SEARCH_LIMIT_MAX);
    }

    /**
     * Finds the top search hit for a free-text query such as {@code Bad Michael Jackson}.
     *
     * @param query Spotify search query
     * @param token valid OAuth token
     * @return the best matching track
     */
    public Track searchFirst(String query, OAuthToken token) {
        return searchWithDiagnostics(query, token).selected();
    }

    /**
     * Searches Spotify and returns ranked candidates plus the selected track for UI/server logs.
     */
    public TrackSearchOutcome searchWithDiagnostics(String query, OAuthToken token) {
        String input = query.trim();
        String spotifyQuery = normalizeTrackQuery(input);
        List<Track> tracks = searchByQuery(spotifyQuery, token, SEARCH_LIMIT_MAX);
        if (tracks.isEmpty()) {
            throw new ValidationException("trackQueries", "No track found for query: " + input);
        }

        Track selected = tracks.getFirst();
        log.info("Spotify search selected track for input='{}' spotifyQuery='{}': name='{}' artist='{}' uri={}",
                input, spotifyQuery, selected.getName(), selected.getArtist(), selected.getId().value());
        return new TrackSearchOutcome(input, spotifyQuery, List.copyOf(tracks), selected);
    }

    /**
     * Searches Spotify for tracks matching a free-text query.
     */
    public List<Track> searchByQuery(String query, OAuthToken token, int limit) {
        String uri = buildSearchUri(query, limit, 0);
        log.info("Spotify search request: q='{}' uri={}", query, uri);

        try {
            SpotifySearchResponse response = spotifyRestClient.get()
                    .uri(uri)
                    .headers(headers -> headers.setBearerAuth(token.accessToken()))
                    .retrieve()
                    .body(SpotifySearchResponse.class);

            if (response == null || response.tracks() == null || response.tracks().items() == null) {
                log.info("Spotify search for q='{}' returned no tracks", query);
                return List.of();
            }

            List<Track> tracks = new ArrayList<>();
            int rank = 1;
            for (SpotifyTrackObject item : response.tracks().items()) {
                if (item == null || item.uri() == null) {
                    continue;
                }
                Track track = spotifyTrackMapper.toDomain(item);
                tracks.add(track);
                log.info(
                        "Spotify search result #{} for q='{}': name='{}' artist='{}' album='{}' uri={}",
                        rank++, query, track.getName(), track.getArtist(), track.getAlbum(), track.getId().value());
            }
            log.info("Spotify search for q='{}' returned {} track(s)", query, tracks.size());
            return tracks;
        } catch (RestClientResponseException ex) {
            throw spotifyApiErrorHandler.handle(ex);
        }
    }

    /**
     * Converts a plain phrase like {@code Bad Michael Jackson} into Spotify field filters
     * ({@code track:Bad artist:Michael Jackson}) unless the query already uses filters.
     */
    String normalizeTrackQuery(String query) {
        String trimmed = query.trim();
        if (trimmed.contains(":")) {
            return trimmed;
        }

        int lastSpace = trimmed.lastIndexOf(' ');
        if (lastSpace <= 0) {
            return "track:" + trimmed;
        }

        int secondLastSpace = trimmed.lastIndexOf(' ', lastSpace - 1);
        if (secondLastSpace <= 0) {
            String track = trimmed.substring(0, lastSpace).trim();
            String artist = trimmed.substring(lastSpace + 1).trim();
            return "track:" + track + " artist:" + artist;
        }

        String track = trimmed.substring(0, secondLastSpace).trim();
        String artist = trimmed.substring(secondLastSpace + 1).trim();
        return "track:" + track + " artist:" + artist;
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
