package com.gabriele.spotifyai.application.preference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Indexing retry policy")
class IndexingRetryPolicyTest {

    private final IndexingRetryPolicy policy = new IndexingRetryPolicy(
            3, Duration.ofSeconds(30), Duration.ofMinutes(10));

    @Test
    @DisplayName("shouldIncreaseTheDelayWithEachAttempt")
    void shouldIncreaseTheDelayWithEachAttempt() {
        assertThat(policy.delayAfter(1)).isEqualTo(Duration.ofSeconds(30));
        assertThat(policy.delayAfter(2)).isEqualTo(Duration.ofSeconds(60));
        assertThat(policy.delayAfter(3)).isEqualTo(Duration.ofSeconds(120));
    }

    @Test
    @DisplayName("shouldCapTheDelayAtTheConfiguredMaximum")
    void shouldCapTheDelayAtTheConfiguredMaximum() {
        IndexingRetryPolicy capped = new IndexingRetryPolicy(
                20, Duration.ofMinutes(1), Duration.ofMinutes(3));

        assertThat(capped.delayAfter(1)).isEqualTo(Duration.ofMinutes(1));
        assertThat(capped.delayAfter(2)).isEqualTo(Duration.ofMinutes(2));
        assertThat(capped.delayAfter(3)).isEqualTo(Duration.ofMinutes(3));
        assertThat(capped.delayAfter(12)).isEqualTo(Duration.ofMinutes(3));
    }

    @Test
    @DisplayName("shouldNotScheduleARetryOnceTheAttemptBudgetIsSpent")
    void shouldNotScheduleARetryOnceTheAttemptBudgetIsSpent() {
        Instant now = Instant.parse("2026-06-01T00:00:00Z");

        assertThat(policy.nextRetryAt(1, now)).contains(now.plusSeconds(30));
        assertThat(policy.nextRetryAt(2, now)).contains(now.plusSeconds(60));
        assertThat(policy.nextRetryAt(3, now)).isEmpty();
    }

    @Test
    @DisplayName("shouldRejectANonPositivePolicy")
    void shouldRejectANonPositivePolicy() {
        assertThatThrownBy(() -> new IndexingRetryPolicy(0, Duration.ofSeconds(30), Duration.ofMinutes(10)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new IndexingRetryPolicy(3, Duration.ofMinutes(10), Duration.ofSeconds(30)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
