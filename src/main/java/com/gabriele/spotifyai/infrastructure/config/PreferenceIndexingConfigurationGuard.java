package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Stops the application when indexing is turned on without its own OpenAI key.
 * An empty embedding key would otherwise inherit the Groq chat key.
 */
@Component
@Profile("!test")
public class PreferenceIndexingConfigurationGuard {

    static final int REQUIRED_DIMENSIONS = 1536;
    static final String REQUIRED_MODEL = "text-embedding-3-small";

    private final PreferenceProperties preferences;
    private final String chatApiKey;
    private final String embeddingApiKey;

    public PreferenceIndexingConfigurationGuard(
            PreferenceProperties preferences,
            @Value("${spring.ai.openai.api-key:}") String chatApiKey,
            @Value("${spring.ai.openai.embedding.api-key:}") String embeddingApiKey) {
        this.preferences = preferences;
        this.chatApiKey = chatApiKey;
        this.embeddingApiKey = embeddingApiKey;
    }

    @PostConstruct
    void validate() {
        if (!preferences.getIndexing().isEnabled()) {
            return;
        }
        if (embeddingApiKey == null || embeddingApiKey.isBlank()) {
            throw new IllegalStateException(
                    "Preference indexing is enabled but OPENAI_EMBEDDING_API_KEY is empty");
        }
        if (embeddingApiKey.equals(chatApiKey)) {
            throw new IllegalStateException(
                    "OPENAI_EMBEDDING_API_KEY must be an OpenAI key, separate from the Groq chat key");
        }
        if (preferences.getEmbedding().getDimensions() != REQUIRED_DIMENSIONS) {
            throw new IllegalStateException(
                    "Embedding dimensions must be " + REQUIRED_DIMENSIONS + " to match vector(1536)");
        }
        if (!REQUIRED_MODEL.equals(preferences.getEmbedding().getModel())) {
            throw new IllegalStateException("The configured embedding model must be " + REQUIRED_MODEL);
        }
    }
}
