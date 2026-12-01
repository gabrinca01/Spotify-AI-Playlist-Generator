package com.gabriele.spotifyai.infrastructure.monitoring;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Preference feedback metrics")
class PreferenceFeedbackMetricsTest {

    @Test
    @DisplayName("shouldCountAggregatesWithoutLabels")
    void shouldCountAggregatesWithoutLabels() {
        var registry = new SimpleMeterRegistry();
        var metrics = new ApplicationMetrics(registry);

        metrics.recordSubmission(true);
        metrics.recordSubmission(false);
        metrics.recordSuggestionCreated();
        metrics.recordSuggestionConfirmed();
        metrics.recordSuggestionRejected();

        assertThat(count(registry, "preference.feedback.submissions")).isEqualTo(2);
        assertThat(count(registry, "preference.feedback.satisfied")).isEqualTo(1);
        assertThat(count(registry, "preference.feedback.unsatisfied")).isEqualTo(1);
        assertThat(count(registry, "preference.suggestions.created")).isEqualTo(1);
        assertThat(count(registry, "preference.suggestions.confirmed")).isEqualTo(1);
        assertThat(count(registry, "preference.suggestions.rejected")).isEqualTo(1);
    }

    private static double count(SimpleMeterRegistry registry, String name) {
        Counter counter = registry.find(name).counter();
        assertThat(counter).isNotNull();
        assertThat(counter.getId().getTags()).isEmpty();
        return counter.count();
    }
}
