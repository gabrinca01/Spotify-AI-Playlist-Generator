package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Stops the application when indexing is turned on without a usable embedding
 * provider. OpenAI still needs its own key, separate from the Groq chat key.
 * Ollama does not.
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
        String provider = preferences.getEmbedding().getProvider();
        if (provider != null && provider.equalsIgnoreCase("ollama")) {
            validateOllama();
            return;
        }
        if (provider != null && !provider.isBlank() && !provider.equalsIgnoreCase("openai")) {
            throw new IllegalStateException("Embedding provider must be openai or ollama");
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
                    "OpenAI embeddings must be " + REQUIRED_DIMENSIONS + " dimensions");
        }
        if (!REQUIRED_MODEL.equals(preferences.getEmbedding().getModel())) {
            throw new IllegalStateException("The configured embedding model must be " + REQUIRED_MODEL);
        }
    }

    private void validateOllama() {
        PreferenceProperties.Embedding embedding = preferences.getEmbedding();
        String model = embedding.getModel();
        if (model == null || model.isBlank() || model.length() > 64 || "text-embedding-3-small".equals(model)) {
            throw new IllegalStateException("Ollama embedding model must be set. bge-m3 is the local model");
        }
        if (embedding.getDimensions() < 1) {
            throw new IllegalStateException("Ollama embedding dimensions must be positive");
        }
        if ("bge-m3".equals(model) && embedding.getDimensions() != 1024) {
            throw new IllegalStateException("bge-m3 embeddings are 1024 dimensions");
        }
        String baseUrl = embedding.getBaseUrl();
        if (baseUrl == null || !(baseUrl.startsWith("http://") || baseUrl.startsWith("https://"))) {
            throw new IllegalStateException("Ollama base URL must start with http:// or https://");
        }
    }
}
