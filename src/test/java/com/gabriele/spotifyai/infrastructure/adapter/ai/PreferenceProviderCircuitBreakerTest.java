package com.gabriele.spotifyai.infrastructure.adapter.ai;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Preference provider circuit breaker")
class PreferenceProviderCircuitBreakerTest {

    @Test
    @DisplayName("shouldOpenRejectHalfOpenAndCloseAfterRecovery")
    void shouldOpenRejectHalfOpenAndCloseAfterRecovery() {
        CircuitBreaker breaker = CircuitBreaker.of("preference-embedding", CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(4)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofMillis(50))
                .permittedNumberOfCallsInHalfOpenState(2)
                .build());

        for (int i = 0; i < 4; i++) {
            try {
                breaker.executeRunnable(() -> {
                    throw new IllegalStateException("provider down");
                });
            } catch (IllegalStateException ignored) {
                // expected recorded failure
            }
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        assertThatThrownBy(() -> breaker.executeRunnable(() -> {
        })).isInstanceOf(CallNotPermittedException.class);

        awaitPermittedCall(breaker);
        breaker.executeRunnable(() -> {
        });
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.HALF_OPEN);

        breaker.executeRunnable(() -> {
        });
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("shouldRetryOnlyTransientFailuresWithinTheAttemptBound")
    void shouldRetryOnlyTransientFailuresWithinTheAttemptBound() {
        AtomicInteger calls = new AtomicInteger();
        String value = BoundedTransientRetry.call(
                2,
                Duration.ofMillis(1),
                () -> {
                    if (calls.incrementAndGet() == 1) {
                        throw new IllegalStateException("transient");
                    }
                    return "ok";
                },
                ex -> true);
        assertThat(value).isEqualTo("ok");
        assertThat(calls.get()).isEqualTo(2);

        AtomicInteger permanent = new AtomicInteger();
        try {
            BoundedTransientRetry.call(
                    3,
                    Duration.ofMillis(1),
                    () -> {
                        permanent.incrementAndGet();
                        throw new IllegalArgumentException("permanent");
                    },
                    ex -> false);
        } catch (IllegalArgumentException ignored) {
            // expected
        }
        assertThat(permanent.get()).isEqualTo(1);
    }

    private static void awaitPermittedCall(CircuitBreaker breaker) {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < deadline) {
            try {
                breaker.acquirePermission();
                breaker.releasePermission();
                return;
            } catch (CallNotPermittedException ignored) {
                try {
                    Thread.sleep(10);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        throw new AssertionError("Circuit breaker did not leave OPEN within 2s");
    }
}
