package com.gabriele.spotifyai.infrastructure.evaluation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Retrieval quality evaluation gate")
class LivePreferenceRetrievalEvalCliTest {

    @Test
    @DisplayName("shouldRefuseToStartWithoutAnExplicitFlagOrASeparateEmbeddingKey")
    void shouldRefuseToStartWithoutAnExplicitFlagOrASeparateEmbeddingKey() {
        assertThat(LivePreferenceRetrievalEvalCli.unavailableReason(
                "false", "openai", "sk-embedding", "gsk-chat", "http://localhost:11434"))
                .get().asString().contains("PREFERENCE_RETRIEVAL_EVAL_ENABLED");
        assertThat(LivePreferenceRetrievalEvalCli.unavailableReason(
                "true", "openai", "  ", "gsk-chat", "http://localhost:11434"))
                .get().asString().contains("OPENAI_EMBEDDING_API_KEY");
        assertThat(LivePreferenceRetrievalEvalCli.unavailableReason(
                "true", "openai", "gsk-chat", "gsk-chat", "http://localhost:11434"))
                .get().asString().contains("separate");
        assertThat(LivePreferenceRetrievalEvalCli.unavailableReason(
                "true", "openai", "sk-embedding", "gsk-chat", "http://localhost:11434"))
                .isEmpty();
        assertThat(LivePreferenceRetrievalEvalCli.unavailableReason(
                "true", "ollama", "", "", "http://localhost:11434"))
                .isEmpty();
        assertThat(LivePreferenceRetrievalEvalCli.unavailableReason(
                "true", "ollama", "", "", "localhost"))
                .get().asString().contains("PREFERENCE_EMBEDDING_BASE_URL");
    }
}
