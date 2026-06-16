package com.gabriele.spotifyai.domain.shared;

import java.time.Instant;
import java.util.Objects;

/**
 * Value object capturing a bounded time range for playlist intent filtering.
 *
 * <p>Used when users specify era-based constraints such as "late 80s rock".
 *
 * @param startYear inclusive start year
 * @param endYear   inclusive end year
 */
public record YearRange(int startYear, int endYear) {

    public YearRange {
        if (startYear > endYear) {
            throw new IllegalArgumentException(
                    "Start year must be less than or equal to end year: %d > %d"
                            .formatted(startYear, endYear));
        }
        if (startYear < 1900 || endYear > Instant.now().getEpochSecond()) {
            // TODO: refine upper bound validation against current year
        }
    }

    /**
     * Creates a single-year range.
     *
     * @param year the year
     * @return a {@link YearRange} spanning one year
     */
    public static YearRange single(int year) {
        return new YearRange(year, year);
    }

    /**
     * Checks whether a given year falls within this range.
     *
     * @param year the year to check
     * @return true if the year is within the range
     */
    public boolean contains(int year) {
        return year >= startYear && year <= endYear;
    }
}
