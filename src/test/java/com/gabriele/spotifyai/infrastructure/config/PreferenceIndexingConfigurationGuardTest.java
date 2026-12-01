package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

    private static PreferenceProperties enabled() {
        PreferenceProperties properties = new PreferenceProperties();
        properties.getIndexing().setEnabled(true);
        properties.getEmbedding().setEnabled(true);
        return properties;
    }
}
