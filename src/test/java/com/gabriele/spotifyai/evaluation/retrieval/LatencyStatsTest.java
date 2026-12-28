package com.gabriele.spotifyai.evaluation.retrieval;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@DisplayName("LatencyStats")
class LatencyStatsTest {

    @Test
    @DisplayName("shouldComputeMeanAndPercentiles")
    void shouldComputeMeanAndPercentiles() {
        LatencyStats stats = new LatencyStats();
        stats.recordSuccess(10_000_000L);
        stats.recordSuccess(20_000_000L);
        stats.recordSuccess(30_000_000L);
        stats.recordSuccess(40_000_000L);
        stats.recordFailure();

        LatencyStats.Snapshot snapshot = stats.snapshot();
        assertThat(snapshot.requests()).isEqualTo(4);
        assertThat(snapshot.failures()).isEqualTo(1);
        assertThat(snapshot.meanMs()).isCloseTo(25.0d, within(0.01d));
        assertThat(snapshot.p50Ms()).isCloseTo(25.0d, within(0.01d));
        assertThat(snapshot.minMs()).isCloseTo(10.0d, within(0.01d));
        assertThat(snapshot.maxMs()).isCloseTo(40.0d, within(0.01d));
    }
}
