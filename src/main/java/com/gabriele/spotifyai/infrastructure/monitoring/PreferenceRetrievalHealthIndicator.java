package com.gabriele.spotifyai.infrastructure.monitoring;

import com.gabriele.spotifyai.application.preference.RetrievalStrategyId;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Reports configured retrieval readiness without calling Ollama or llama.cpp.
 *
 * <p>An unavailable local reranker does not mark the application down when the
 * active strategy is embedding-only. This indicator is informational for operators.
 */
@Component("preferenceRetrieval")
public class PreferenceRetrievalHealthIndicator implements HealthIndicator {

    private final PreferenceProperties preferences;

    public PreferenceRetrievalHealthIndicator(PreferenceProperties preferences) {
        this.preferences = preferences;
    }

    @Override
    public Health health() {
        PreferenceProperties.Retrieval retrieval = preferences.getRetrieval();
        PreferenceProperties.Embedding embedding = preferences.getEmbedding();
        PreferenceProperties.Rerank rerank = preferences.getRerank();
        String strategy = retrieval.getStrategy() == null || retrieval.getStrategy().isBlank()
                ? RetrievalStrategyId.EMBEDDING_ONLY_V1.id()
                : retrieval.getStrategy().trim();

        Health.Builder builder = Health.up()
                .withDetail("retrievalEnabled", retrieval.isEnabled())
                .withDetail("strategy", strategy)
                .withDetail("embeddingProvider", embedding.getProvider())
                .withDetail("embeddingModel", embedding.getModel())
                .withDetail("embeddingDimensions", embedding.getDimensions())
                .withDetail("rerankEnabled", rerank.isEnabled())
                .withDetail("rerankModel", rerank.getModel())
                .withDetail("fallbackPolicy", retrieval.getFallbackPolicy());

        if (!retrieval.isEnabled()) {
            return builder.withDetail("state", "disabled").build();
        }
        if (!embedding.isEnabled()) {
            return Health.down()
                    .withDetail("state", "retrieval_enabled_without_embedding")
                    .withDetail("strategy", strategy)
                    .build();
        }
        if (RetrievalStrategyId.EMBEDDING_RERANKER_ABSTENTION_V1.id().equalsIgnoreCase(strategy)
                && !rerank.isEnabled()) {
            return Health.down()
                    .withDetail("state", "experimental_strategy_requires_rerank")
                    .withDetail("strategy", strategy)
                    .build();
        }
        return builder.withDetail("state", "configured").build();
    }
}
