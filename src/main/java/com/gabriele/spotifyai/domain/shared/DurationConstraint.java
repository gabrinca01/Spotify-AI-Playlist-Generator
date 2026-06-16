package com.gabriele.spotifyai.domain.shared;

import java.util.Objects;

/**
 * Value object representing a bounded duration for playlist generation.
 *
 * <p>Encapsulates duration constraints extracted from natural language,
 * e.g. "2-hour rock playlist".
 *
 * @param minutes total target duration in minutes
 */
public record DurationConstraint(int minutes) {

    private static final int MIN_MINUTES = 5;
    private static final int MAX_MINUTES = 480;

    public DurationConstraint {
        if (minutes < MIN_MINUTES || minutes > MAX_MINUTES) {
            throw new IllegalArgumentException(
                    "Duration must be between %d and %d minutes, got %d"
                            .formatted(MIN_MINUTES, MAX_MINUTES, minutes));
        }
    }

    /**
     * Creates a duration constraint from hours.
     *
     * @param hours the number of hours
     * @return a {@link DurationConstraint}
     */
    public static DurationConstraint ofHours(int hours) {
        return new DurationConstraint(hours * 60);
    }

    /**
     * Estimates the number of tracks needed given average track length.
     *
     * @param averageTrackMinutes average track duration in minutes
     * @return estimated track count
     */
    public int estimateTrackCount(int averageTrackMinutes) {
        Objects.requireNonNull(averageTrackMinutes);
        // TODO: implement estimation with rounding strategy
        return 0;
    }
}
