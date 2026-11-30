package com.gabriele.spotifyai.infrastructure.adapter.spotify;

import com.gabriele.spotifyai.application.dto.result.TrackSearchOutcome;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Searches Spotify catalog via {@code GET /search} per OpenAPI schema.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpotifyTrackSearcher {

    /** Spotify /search max {@code limit} (reduced from 50 in Feb 2026 API changes). */
    private static final int SEARCH_LIMIT_MAX = 10;
    /** Hard cap on search pages per artist (10 pages × 10 = 100 raw hits scanned). */
    private static final int ARTIST_SEARCH_MAX_PAGES = 10;

    private final RestClient spotifyRestClient;
    private final SpotifyApiErrorHandler spotifyApiErrorHandler;
    private final SpotifyTrackMapper spotifyTrackMapper;

    /**
     * Executes Spotify search API calls based on structured intent.
     *
     * <p>This first AI slice searches per artist so a request like
     * "10 songs by Michael Jackson and Queen" returns candidates from both.
     */
    public List<Track> search(PlaylistIntent intent, OAuthToken token) {
        if (!intent.getArtists().isEmpty()) {
            List<Track> tracks = new ArrayList<>();
            for (String artist : intent.getArtists()) {
                tracks.addAll(searchByArtist(artist, token, SEARCH_LIMIT_MAX));
            }
            return tracks;
        }
        String query = buildSearchQuery(intent);
        if (query.isBlank()) {
            return List.of();
        }
        return searchByQuery(query, token, SEARCH_LIMIT_MAX);
    }

    /**
     * Translates semantic {@link TrackSearchCriteria} into Spotify field filters and executes search.
     *
     * <p>Artist searches resolve the catalog artist id first. Year/title/album filters are applied
     * in-process because Spotify field filters are relevance-based, not hard constraints.
     */
    public List<Track> search(TrackSearchCriteria criteria, OAuthToken token) {
        int keep = criteria.limit();
        List<Track> tracks;
        if (criteria.hasArtist()) {
            tracks = searchByArtist(criteria.artist(), token, keep);
        } else {
            String query = toSpotifyQuery(criteria);
            tracks = collectByQuery(query, token, keep);
        }
        tracks = applySemanticFilters(tracks, criteria);
        if (tracks.size() > keep) {
            tracks = tracks.subList(0, keep);
        }
        log.info(
                "Semantic catalog search artist='{}' genre='{}' year={} rawMatched={}",
                criteria.artist(), criteria.genre(), criteria.yearRange(), tracks.size());
        return List.copyOf(tracks);
    }

    /**
     * Builds Spotify {@code q} from semantic fields. Never accepts a caller-supplied URL.
     */
    String toSpotifyQuery(TrackSearchCriteria criteria) {
        var builder = new StringBuilder();
        appendQuoted(builder, "track", criteria.track());
        appendQuoted(builder, "artist", criteria.artist());
        appendQuoted(builder, "album", criteria.album());
        if (criteria.genre() != null) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append("genre:").append(criteria.genre());
        }
        if (criteria.yearRange() != null) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append("year:").append(criteria.yearRange().startYear())
                    .append('-').append(criteria.yearRange().endYear());
        }
        return builder.toString().trim();
    }

    private static void appendQuoted(StringBuilder builder, String field, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (!builder.isEmpty()) {
            builder.append(' ');
        }
        builder.append(field).append(":\"").append(value).append('"');
    }

    private List<Track> collectByQuery(String query, OAuthToken token, int keep) {
        if (query.isBlank()) {
            return List.of();
        }
        List<Track> collected = new ArrayList<>();
        int offset = 0;
        int maxPages = pagesNeededFor(keep);
        for (int page = 0; page < maxPages && collected.size() < keep; page++) {
            List<SpotifyTrackObject> items = fetchTrackItems(query, token, SEARCH_LIMIT_MAX, offset);
            if (items.isEmpty()) {
                break;
            }
            for (SpotifyTrackObject item : items) {
                collected.add(spotifyTrackMapper.toDomain(item));
                if (collected.size() >= keep) {
                    break;
                }
            }
            if (items.size() < SEARCH_LIMIT_MAX) {
                break;
            }
            offset += SEARCH_LIMIT_MAX;
        }
        return collected;
    }

    private List<Track> applySemanticFilters(List<Track> tracks, TrackSearchCriteria criteria) {
        List<Track> filtered = tracks;
        if (criteria.track() != null) {
            filtered = filtered.stream()
                    .filter(t -> containsIgnoreCase(t.getName(), criteria.track()))
                    .toList();
        }
        if (criteria.album() != null) {
            filtered = filtered.stream()
                    .filter(t -> t.getAlbum() != null && containsIgnoreCase(t.getAlbum(), criteria.album()))
                    .toList();
        }
        if (criteria.yearRange() != null) {
            List<Track> inRange = filtered.stream()
                    .filter(t -> t.matchesYearRange(criteria.yearRange()))
                    .toList();
            if (!inRange.isEmpty()) {
                filtered = inRange;
            } else {
                log.info(
                        "Year filter {} matched 0 tracks with known release years; keeping unfiltered hits",
                        criteria.yearRange());
            }
        }
        return filtered;
    }

    private static boolean containsIgnoreCase(String value, String needle) {
        return value != null && needle != null
                && value.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT));
    }

    /**
     * Resolves the Spotify artist, then searches tracks and keeps hits credited to that artist ID.
     *
     * <p>Field filters alone are unreliable (soft matching / encoding quirks), so we resolve
     * {@code type=artist} first and filter track credits by the canonical Spotify artist id.
     */
    public List<Track> searchByArtist(String artistName, OAuthToken token, int limit) {
        String trimmed = artistName == null ? "" : artistName.trim();
        if (trimmed.isBlank()) {
            return List.of();
        }

        Optional<ResolvedArtist> resolved = resolveArtist(trimmed, token);
        if (resolved.isEmpty()) {
            log.warn("No Spotify artist resolved for '{}'", trimmed);
            return List.of();
        }

        ResolvedArtist artist = resolved.get();
        String query = artistTrackQuery(artist.name());
        int keep = Math.max(1, limit);
        List<Track> matched = collectTracksForArtist(artist, query, token, keep);

        if (matched.isEmpty()) {
            // Field filters can still miss; fall back to free-text + id filter.
            String fallbackQuery = artist.name();
            log.info(
                    "No tracks for q='{}'; retrying free-text q='{}' for artist id={}",
                    query, fallbackQuery, artist.id());
            matched = collectTracksForArtist(artist, fallbackQuery, token, keep);
        }

        return matched;
    }

    private List<Track> collectTracksForArtist(
            ResolvedArtist artist, String query, OAuthToken token, int keep) {
        List<Track> matched = new ArrayList<>();
        int rawCount = 0;
        int offset = 0;

        log.info(
                "Searching tracks for artist id={} name='{}' q='{}' want={}",
                artist.id(), artist.name(), query, keep);

        int maxPages = pagesNeededFor(keep);
        for (int page = 0; page < maxPages && matched.size() < keep; page++) {
            List<SpotifyTrackObject> items = fetchTrackItems(query, token, SEARCH_LIMIT_MAX, offset);
            if (items.isEmpty()) {
                break;
            }
            rawCount += items.size();

            for (SpotifyTrackObject item : items) {
                if (!trackCreditsMatchArtistId(artist.id(), item)
                        && !trackCreditsMatchArtist(artist.name(), item)) {
                    log.info(
                            "Dropping non-matching search hit for artist='{}' (id={}): name='{}' artists={}",
                            artist.name(), artist.id(), item.name(), creditedArtistNames(item));
                    continue;
                }
                Track track = spotifyTrackMapper.toDomain(item);
                matched.add(track);
                log.info(
                        "Artist-matched result #{} for '{}': name='{}' artist='{}' uri={}",
                        matched.size(), artist.name(), track.getName(), track.getArtist(), track.getId().value());
                if (matched.size() >= keep) {
                    break;
                }
            }

            if (items.size() < SEARCH_LIMIT_MAX) {
                break;
            }
            offset += SEARCH_LIMIT_MAX;
        }

        log.info(
                "Artist-filtered search for '{}' (id={}) q='{}': raw={} matched={}",
                artist.name(), artist.id(), query, rawCount, matched.size());
        return matched;
    }

    static String artistTrackQuery(String artistName) {
        return "artist:\"" + artistName + "\"";
    }

    /**
     * Spotify returns at most 10 tracks per search page; request enough pages for {@code keep}
     * and double for soft-filter losses, capped at {@link #ARTIST_SEARCH_MAX_PAGES}.
     */
    static int pagesNeededFor(int keep) {
        int want = Math.max(1, keep);
        int pages = (int) Math.ceil((want * 2.0) / SEARCH_LIMIT_MAX);
        return Math.min(ARTIST_SEARCH_MAX_PAGES, Math.max(1, pages));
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
        List<SpotifyTrackObject> items = fetchTrackItems(query, token, limit, 0);
        List<Track> tracks = new ArrayList<>();
        int rank = 1;
        for (SpotifyTrackObject item : items) {
            Track track = spotifyTrackMapper.toDomain(item);
            tracks.add(track);
            log.info(
                    "Spotify search result #{} for q='{}': name='{}' artist='{}' album='{}' uri={}",
                    rank++, query, track.getName(), track.getArtist(), track.getAlbum(), track.getId().value());
        }
        log.info("Spotify search for q='{}' returned {} track(s)", query, tracks.size());
        return tracks;
    }

    /**
     * Resolves a user/AI artist string to a Spotify catalog artist (exact name preferred).
     */
    Optional<ResolvedArtist> resolveArtist(String artistName, OAuthToken token) {
        SpotifySearchResponse response = executeSearch(artistName, "artist", SEARCH_LIMIT_MAX, 0, token);
        if (response == null || response.artists() == null || response.artists().items() == null) {
            return Optional.empty();
        }

        List<SpotifySearchResponse.SpotifyArtistObject> items = response.artists().items().stream()
                .filter(a -> a != null && a.id() != null && a.name() != null && !a.name().isBlank())
                .toList();
        if (items.isEmpty()) {
            return Optional.empty();
        }

        String wanted = normalizeArtistName(artistName);
        for (SpotifySearchResponse.SpotifyArtistObject candidate : items) {
            if (normalizeArtistName(candidate.name()).equals(wanted)) {
                log.info(
                        "Artist resolve '{}' exact match: id={} name='{}'",
                        artistName, candidate.id(), candidate.name());
                return Optional.of(new ResolvedArtist(candidate.id(), candidate.name()));
            }
        }

        SpotifySearchResponse.SpotifyArtistObject fallback = items.getFirst();
        log.info(
                "Artist resolve '{}' using top hit: id={} name='{}'",
                artistName, fallback.id(), fallback.name());
        return Optional.of(new ResolvedArtist(fallback.id(), fallback.name()));
    }

    private List<SpotifyTrackObject> fetchTrackItems(String query, OAuthToken token, int limit, int offset) {
        SpotifySearchResponse response = executeSearch(query, "track", limit, offset, token);
        if (response == null || response.tracks() == null || response.tracks().items() == null) {
            log.info("Spotify search for q='{}' returned no tracks", query);
            return List.of();
        }

        List<SpotifyTrackObject> items = new ArrayList<>();
        for (SpotifyTrackObject item : response.tracks().items()) {
            if (item != null && item.uri() != null) {
                items.add(item);
            }
        }
        return items;
    }

    private SpotifySearchResponse executeSearch(
            String query, String type, int limit, int offset, OAuthToken token) {
        int cappedLimit = Math.min(Math.max(limit, 1), SEARCH_LIMIT_MAX);
        int safeOffset = Math.max(offset, 0);
        log.info(
                "Spotify search request: q='{}' type={} limit={} offset={}",
                query, type, cappedLimit, safeOffset);

        try {
            // Pass raw query values so RestClient encodes once (pre-encoded URIs can double-encode).
            return spotifyRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path(SpotifyApiPaths.SEARCH)
                            .queryParam("q", query)
                            .queryParam("type", type)
                            .queryParam("limit", cappedLimit)
                            .queryParam("offset", safeOffset)
                            .build())
                    .headers(headers -> headers.setBearerAuth(token.accessToken()))
                    .retrieve()
                    .body(SpotifySearchResponse.class);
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

    boolean trackCreditsMatchArtistId(String artistId, SpotifyTrackObject track) {
        if (artistId == null || artistId.isBlank() || track == null || track.artists() == null) {
            return false;
        }
        for (SpotifyTrackObject.SpotifyArtistObject artist : track.artists()) {
            if (artist != null && artistId.equals(artist.id())) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when any Spotify artist credit on the track matches the requested artist name.
     */
    boolean trackCreditsMatchArtist(String requestedArtist, SpotifyTrackObject track) {
        if (track == null || track.artists() == null || track.artists().isEmpty()) {
            return false;
        }
        for (SpotifyTrackObject.SpotifyArtistObject artist : track.artists()) {
            if (artist != null && artistMatches(requestedArtist, artist.name())) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when a credited artist name matches the requested artist.
     * Accepts exact match and collaboration forms like {@code Artist feat. X} / {@code A, B}.
     */
    boolean artistMatches(String requestedArtist, String trackArtist) {
        if (requestedArtist == null || trackArtist == null) {
            return false;
        }
        String wanted = normalizeArtistName(requestedArtist);
        if (wanted.isEmpty()) {
            return false;
        }
        String actual = normalizeArtistName(trackArtist);
        if (actual.equals(wanted)) {
            return true;
        }
        for (String credit : splitArtistCredits(trackArtist)) {
            if (credit.equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Splits a credited artist string into individual names, then normalizes each credit.
     */
    List<String> splitArtistCredits(String trackArtist) {
        if (trackArtist == null || trackArtist.isBlank()) {
            return List.of();
        }
        String prepared = Normalizer.normalize(trackArtist.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
        String[] parts = prepared.split("\\s*(?:,|&|/|feat\\.?|ft\\.?|featuring|with)\\s*");
        List<String> credits = new ArrayList<>();
        for (String part : parts) {
            String credit = normalizeArtistName(part);
            if (!credit.isEmpty()) {
                credits.add(credit);
            }
        }
        return credits;
    }

    String normalizeArtistName(String name) {
        String nfd = Normalizer.normalize(name.trim(), Normalizer.Form.NFD);
        String withoutMarks = nfd.replaceAll("\\p{M}+", "");
        return withoutMarks
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9\\s&]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String creditedArtistNames(SpotifyTrackObject track) {
        if (track.artists() == null || track.artists().isEmpty()) {
            return "[]";
        }
        return track.artists().stream()
                .map(a -> a == null ? "?" : a.name())
                .toList()
                .toString();
    }

    record ResolvedArtist(String id, String name) {}
}
