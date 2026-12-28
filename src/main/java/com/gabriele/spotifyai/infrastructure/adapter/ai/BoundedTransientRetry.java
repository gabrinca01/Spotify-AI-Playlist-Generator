package com.gabriele.spotifyai.infrastructure.adapter.ai;

import java.time.Duration;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Bounded retry for transient provider failures. Permanent failures are not retried.
 * Sleeps briefly between attempts and never loops without a ceiling.
 */
final class BoundedTransientRetry {

    private BoundedTransientRetry() {
    }

    static <T> T call(int maxAttempts, Duration pause, Supplier<T> action, Predicate<RuntimeException> retryable) {
        int attempts = Math.max(1, Math.min(maxAttempts, 3));
        RuntimeException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return action.get();
            } catch (RuntimeException ex) {
                last = ex;
                if (attempt >= attempts || !retryable.test(ex)) {
                    throw ex;
                }
                sleep(pause);
            }
        }
        throw last;
    }

    private static void sleep(Duration pause) {
        if (pause == null || pause.isZero() || pause.isNegative()) {
            return;
        }
        try {
            Thread.sleep(Math.min(pause.toMillis(), 1_000L));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
