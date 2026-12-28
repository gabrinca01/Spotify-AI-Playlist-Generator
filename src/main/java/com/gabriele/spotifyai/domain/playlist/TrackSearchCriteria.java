package com.gabriele.spotifyai.domain.playlist;

import com.gabriele.spotifyai.domain.shared.YearRange;

import java.util.Objects;

/**
 * Semantic catalog search specification.
 *
 * <p>This is the operational counterpart to {@link PlaylistIntent}: intent describes
 * the whole playlist request; criteria describe a single Spotify catalog lookup.
 * Adapters translate these fields into Spotify {@code GET /search} query syntax.
 */
public record TrackSearchCriteria(
        String artist,
        String track,
        String album,
        String genre,
        String keywords,
        YearRange yearRange,
        int limit) {

    public static final int DEFAULT_LIMIT = 10;
    public static final int MAX_LIMIT = 30;
    public static final int MAX_TEXT_LENGTH = 120;

    public TrackSearchCriteria {
        artist = blankToNull(artist);
        track = blankToNull(track);
        album = blankToNull(album);
        genre = blankToNull(genre);
        keywords = blankToNull(keywords);
        rejectUrl(artist, "artist");
        rejectUrl(track, "track");
        rejectUrl(album, "album");
        rejectUrl(genre, "genre");
        rejectUrl(keywords, "keywords");
        if (artist == null && track == null && album == null && genre == null && keywords == null && yearRange == null) {
            throw new IllegalArgumentException(
                    "At least one search criterion is required (artist, track, album, genre, keywords, or year)");
        }
        if (limit <= 0) {
            limit = DEFAULT_LIMIT;
        }
        if (limit > MAX_LIMIT) {
            limit = MAX_LIMIT;
        }
    }

    public static TrackSearchCriteria ofArtist(String artist, int limit) {
        return new TrackSearchCriteria(artist, null, null, null, null, null, limit);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException(
                    "Search text must be at most %d characters".formatted(MAX_TEXT_LENGTH));
        }
        return trimmed;
    }

    private static void rejectUrl(String value, String field) {
        if (value == null) {
            return;
        }
        String lower = value.toLowerCase();
        if (lower.contains("://") || lower.contains("/v1/") || lower.contains("api.spotify.com")) {
            throw new IllegalArgumentException("Field '%s' must not contain URLs or API paths".formatted(field));
        }
    }

    public boolean hasArtist() {
        return artist != null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TrackSearchCriteria that)) {
            return false;
        }
        return limit == that.limit
                && Objects.equals(artist, that.artist)
                && Objects.equals(track, that.track)
                && Objects.equals(album, that.album)
                && Objects.equals(genre, that.genre)
                && Objects.equals(keywords, that.keywords)
                && Objects.equals(yearRange, that.yearRange);
    }

    @Override
    public int hashCode() {
        return Objects.hash(artist, track, album, genre, keywords, yearRange, limit);
    }
}
