package com.gabriele.spotifyai.evaluation.model;

/**
 * Token / cost measurements when the provider exposes them.
 *
 * <p>Null fields mean <em>unavailable</em> — never coerce missing provider data to zero.
 */
public record UsageMetrics(
        Integer inputTokens,
        Integer outputTokens,
        Integer totalTokens,
        Double estimatedCostUsd) {

    public static UsageMetrics unavailable() {
        return new UsageMetrics(null, null, null, null);
    }

    public boolean hasTokenData() {
        return inputTokens != null || outputTokens != null || totalTokens != null;
    }
}
