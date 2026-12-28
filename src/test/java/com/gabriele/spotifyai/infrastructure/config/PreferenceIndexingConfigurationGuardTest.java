package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Preference indexing configuration")
class PreferenceIndexingConfigurationGuardTest {

    @Test
    @DisplayName("shouldAllowADisabledIndexerWithoutAnEmbeddingKey")
    void shouldAllowADisabledIndexerWithoutAnEmbeddingKey() {
        var guard = new PreferenceIndexingConfigurationGuard(new PreferenceProperties(), "gsk-chat", "");

        assertThatCode(guard::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("shouldRejectIndexingWithoutASeparateOpenAiKey")
    void shouldRejectIndexingWithoutASeparateOpenAiKey() {
        PreferenceProperties properties = enabled();

        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "gsk-chat", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OPENAI_EMBEDDING_API_KEY");
        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "gsk-chat", "gsk-chat").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Groq");
    }

    @Test
    @DisplayName("shouldAcceptTheApprovedModelWhenTheKeyIsIndependent")
    void shouldAcceptTheApprovedModelWhenTheKeyIsIndependent() {
        var guard = new PreferenceIndexingConfigurationGuard(enabled(), "gsk-chat", "sk-embedding");

        assertThatCode(guard::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("shouldRequireAnEmbeddingKeyForRetrievalWithoutStartingTheWorker")
    void shouldRequireAnEmbeddingKeyForRetrievalWithoutStartingTheWorker() {
        PreferenceProperties retrievalOnly = new PreferenceProperties();
        retrievalOnly.getRetrieval().setEnabled(true);

        assertThat(retrievalOnly.getIndexing().isEnabled()).isFalse();
        assertThat(retrievalOnly.getIndexing().isWorkerEnabled()).isFalse();
        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(retrievalOnly, "gsk-chat", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OPENAI_EMBEDDING_API_KEY");
        assertThatCode(() -> new PreferenceIndexingConfigurationGuard(retrievalOnly, "gsk-chat", "sk-embedding").validate())
                .doesNotThrowAnyException();
        assertThat(retrievalOnly.getIndexing().isWorkerEnabled()).isFalse();
        assertThat(retrievalOnly.getRerank().isEnabled()).isFalse();
        assertThat(retrievalOnly.getRetrieval().parsedMaxCosineDistance()).isNull();
    }

    @Test
    @DisplayName("shouldLeaveTheCrossEncoderOffUnlessItIsConfigured")
    void shouldLeaveTheCrossEncoderOffUnlessItIsConfigured() {
        PreferenceProperties properties = new PreferenceProperties();
        properties.getRerank().setEnabled(true);
        properties.getRerank().setBaseUrl("not-a-url");

        assertThat(properties.getIndexing().isWorkerEnabled()).isFalse();
        assertThat(properties.getRetrieval().parsedMaxCosineDistance()).isNull();
        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "gsk-chat", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("http://");

        properties.getRerank().setBaseUrl("http://127.0.0.1:11435");
        assertThatCode(() -> new PreferenceIndexingConfigurationGuard(properties, "gsk-chat", "").validate())
                .doesNotThrowAnyException();
        assertThat(properties.getIndexing().isWorkerEnabled()).isFalse();
    }

    @Test
    @DisplayName("shouldAllowOllamaWithoutAnOpenAiKeyAndWithoutTheWorker")
    void shouldAllowOllamaWithoutAnOpenAiKeyAndWithoutTheWorker() {
        PreferenceProperties properties = new PreferenceProperties();
        properties.getRetrieval().setEnabled(true);
        properties.getEmbedding().setProvider("ollama");
        properties.getEmbedding().setModel("bge-m3");
        properties.getEmbedding().setDimensions(1024);

        assertThat(properties.getIndexing().isEnabled()).isFalse();
        assertThat(properties.getIndexing().isWorkerEnabled()).isFalse();
        assertThatCode(() -> new PreferenceIndexingConfigurationGuard(properties, "gsk-chat", "").validate())
                .doesNotThrowAnyException();
        assertThat(properties.getIndexing().isWorkerEnabled()).isFalse();
        properties.getEmbedding().setDimensions(1536);
        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "gsk-chat", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("1024");
    }

    @Test
    @DisplayName("shouldRejectAnInvalidDistanceCutoffBeforeRetrievalStarts")
    void shouldRejectAnInvalidDistanceCutoffBeforeRetrievalStarts() {
        PreferenceProperties properties = new PreferenceProperties();
        assertThat(properties.getRetrieval().isEnabled()).isFalse();
        assertThat(properties.getIndexing().isWorkerEnabled()).isFalse();

        properties.getRetrieval().setMaxCosineDistance("2.1");
        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("max-cosine-distance");
        properties.getRetrieval().setMaxCosineDistance("-0.01");
        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("max-cosine-distance");
        properties.getRetrieval().setMaxCosineDistance("not-a-number");
        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("max-cosine-distance");

        properties.getRetrieval().setMaxCosineDistance("0");
        assertThatCode(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .doesNotThrowAnyException();
        properties.getRetrieval().setMaxCosineDistance("2");
        assertThatCode(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .doesNotThrowAnyException();
        properties.getRetrieval().setMaxCosineDistance("");
        assertThatCode(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .doesNotThrowAnyException();
        assertThat(properties.getIndexing().isWorkerEnabled()).isFalse();
    }

    @Test
    @DisplayName("shouldRejectExperimentalStrategyWithoutExplicitThresholds")
    void shouldRejectExperimentalStrategyWithoutExplicitThresholds() {
        PreferenceProperties properties = new PreferenceProperties();
        properties.getRetrieval().setStrategy("embedding-reranker-abstention-v1");
        properties.getRerank().setEnabled(true);

        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("max-distance-for-abstention");

        properties.getRetrieval().setMaxDistanceForAbstention("0.4");
        assertThatThrownBy(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("min-rerank-score");

        properties.getRetrieval().setMinRerankScore("-0.1");
        assertThatCode(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("shouldKeepEmbeddingOnlyAsTheSafeDefaultStrategy")
    void shouldKeepEmbeddingOnlyAsTheSafeDefaultStrategy() {
        PreferenceProperties properties = new PreferenceProperties();
        assertThat(properties.getRetrieval().getStrategy()).isEqualTo("embedding-only-v1");
        assertThat(properties.getRerank().isEnabled()).isFalse();
        assertThat(properties.getRetrieval().parsedMaxDistanceForAbstention()).isNull();
        assertThat(properties.getRetrieval().parsedMinRerankScore()).isNull();
        assertThatCode(() -> new PreferenceIndexingConfigurationGuard(properties, "", "").validate())
                .doesNotThrowAnyException();
    }

    private static PreferenceProperties enabled() {
        PreferenceProperties properties = new PreferenceProperties();
        properties.getIndexing().setEnabled(true);
        properties.getEmbedding().setEnabled(true);
        return properties;
    }
}
