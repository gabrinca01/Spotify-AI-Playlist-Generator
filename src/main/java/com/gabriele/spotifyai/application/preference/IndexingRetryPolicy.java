package com.gabriele.spotifyai.application.preference;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Decides when a failed indexing attempt may run again.
 *
 * <p>The delay after attempt {@code n} is the initial delay doubled {@code n - 1} times,
 * and never longer than the configured maximum. No randomness is added.
 * An attempt count that has already reached the maximum is not scheduled.
 */
public final class IndexingRetryPolicy {

    private final int maxAttempts;
    private final Duration initialDelay;
    private final Duration maxDelay;

    public IndexingRetryPolicy(int maxAttempts, Duration initialDelay, Duration maxDelay) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
        if (initialDelay == null || initialDelay.isZero() || initialDelay.isNegative()) {
            throw new IllegalArgumentException("initialDelay must be positive");
        }
        if (maxDelay == null || maxDelay.compareTo(initialDelay) < 0) {
            throw new IllegalArgumentException("maxDelay must be at least the initial delay");
        }
        this.maxAttempts = maxAttempts;
        this.initialDelay = initialDelay;
        this.maxDelay = maxDelay;
    }

    public int maxAttempts() {
        return maxAttempts;
    }

    /**
     * @param attemptsUsed attempts already counted, including the one that just failed
     * @param now          time the failure was recorded
     * @return when the memory may be queued again, or empty when the budget is spent
     */
    public Optional<Instant> nextRetryAt(int attemptsUsed, Instant now) {
        if (attemptsUsed >= maxAttempts) {
            return Optional.empty();
        }
        return Optional.of(now.plus(delayAfter(attemptsUsed)));
    }

    /**
     * @param attemptsUsed attempts already counted, at least 1
     * @return delay before the next attempt, capped at the configured maximum
     */
    public Duration delayAfter(int attemptsUsed) {
        if (attemptsUsed < 1) {
            throw new IllegalArgumentException("attemptsUsed must be at least 1");
        }
        Duration delay = initialDelay;
        for (int step = 1; step < attemptsUsed; step++) {
            if (delay.compareTo(maxDelay) >= 0) {
                return maxDelay;
            }
            try {
                Duration doubled = delay.multipliedBy(2);
                delay = doubled.compareTo(maxDelay) > 0 ? maxDelay : doubled;
            } catch (ArithmeticException overflow) {
                return maxDelay;
            }
        }
        return delay;
    }
}
