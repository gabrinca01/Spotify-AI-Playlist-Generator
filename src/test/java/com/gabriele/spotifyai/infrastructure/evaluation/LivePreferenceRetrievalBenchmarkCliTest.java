package com.gabriele.spotifyai.infrastructure.evaluation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("LivePreferenceRetrievalBenchmarkCli")
class LivePreferenceRetrievalBenchmarkCliTest {

    @Test
    @DisplayName("shouldRefuseToRunUnlessExplicitlyEnabled")
    void shouldRefuseToRunUnlessExplicitlyEnabled() {
        assertThat(LivePreferenceRetrievalBenchmarkCli.unavailableReason(
                "false", "ollama", "http://localhost:11434").orElseThrow())
                .contains("PREFERENCE_RETRIEVAL_BENCHMARK_ENABLED=true");
        assertThat(LivePreferenceRetrievalBenchmarkCli.unavailableReason(
                "true", "openai", "http://localhost:11434").orElseThrow())
                .contains("ollama");
        assertThat(LivePreferenceRetrievalBenchmarkCli.unavailableReason(
                "true", "ollama", "http://localhost:11434"))
                .isEmpty();
    }
}
