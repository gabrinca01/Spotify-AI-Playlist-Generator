package com.gabriele.spotifyai.application.search;

import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.shared.exception.ValidationException;

import java.time.Year;

/**
 * Validates semantic search requests into {@link TrackSearchCriteria}.
 */
public final class SearchCriteriaFactory {

    private SearchCriteriaFactory() {}

    public static TrackSearchCriteria toCriteria(TrackSearchToolRequest request) {
        if (request == null) {
            throw new ValidationException("search", "Search request is required");
        }
        try {
            return new TrackSearchCriteria(
                    request.artist(),
                    request.track(),
                    request.album(),
                    request.genre(),
                    request.keywords(),
                    mapYearRange(request.yearFrom(), request.yearTo()),
                    request.limit() == null ? TrackSearchCriteria.DEFAULT_LIMIT : request.limit());
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("search", ex.getMessage());
        }
    }

    public static String summarize(TrackSearchCriteria criteria) {
        StringBuilder builder = new StringBuilder();
        append(builder, "artist", criteria.artist());
        append(builder, "track", criteria.track());
        append(builder, "album", criteria.album());
        append(builder, "genre", criteria.genre());
        append(builder, "keywords", criteria.keywords());
        if (criteria.yearRange() != null) {
            append(builder, "year",
                    criteria.yearRange().startYear() + "-" + criteria.yearRange().endYear());
        }
        append(builder, "limit", String.valueOf(criteria.limit()));
        return builder.toString();
    }

    private static YearRange mapYearRange(Integer yearFrom, Integer yearTo) {
        if (yearFrom == null && yearTo == null) {
            return null;
        }
        int current = Year.now().getValue();
        int start = yearFrom == null ? yearTo : yearFrom;
        int end = yearTo == null ? yearFrom : yearTo;
        if (start < 1900 || end > current || start > end) {
            throw new ValidationException(
                    "yearFrom",
                    "Year range must be between 1900 and %d with yearFrom <= yearTo".formatted(current));
        }
        return new YearRange(start, end);
    }

    private static void append(StringBuilder builder, String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (!builder.isEmpty()) {
            builder.append(' ');
        }
        builder.append(key).append('=').append(value);
    }
}
