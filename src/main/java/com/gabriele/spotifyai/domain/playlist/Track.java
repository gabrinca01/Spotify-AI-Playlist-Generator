package com.gabriele.spotifyai.domain.playlist;

import com.gabriele.spotifyai.domain.shared.YearRange;
import lombok.Builder;
import lombok.Getter;

/**
 * Value object representing a track within a playlist context.
 *
 * <p>Immutable snapshot of track metadata at the time of playlist creation.
 */
@Getter
@Builder
public class Track {

    private final TrackId id;
    private final String name;
    private final String artist;
    private final String album;
    private final int durationMs;
    private final Integer releaseYear;
    private final Boolean explicit;

    /**
     * Checks whether this track matches a year range constraint.
     *
     * @param yearRange the year range to match
     * @return true if the track falls within the range
     */
    public boolean matchesYearRange(YearRange yearRange) {
        if (releaseYear == null) {
            return false;
        }
        return yearRange.contains(releaseYear);
    }

    /**
     * Returns duration in minutes for playlist duration calculations.
     *
     * @return duration in minutes
     */
    public double durationMinutes() {
        return durationMs / 60_000.0;
    }

    public boolean isExplicit() {
        return Boolean.TRUE.equals(explicit);
    }
}
