package com.gabriele.spotifyai.domain.shared;

import java.time.Year;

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
        int currentYear = Year.now().getValue();
        if (startYear < 1900 || endYear > currentYear) {
            throw new IllegalArgumentException(
                    "Year range must be between 1900 and %d, got %d-%d"
                            .formatted(currentYear, startYear, endYear));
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
