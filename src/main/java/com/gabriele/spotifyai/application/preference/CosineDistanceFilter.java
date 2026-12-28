package com.gabriele.spotifyai.application.preference;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;

import java.util.ArrayList;
import java.util.List;

/**
 * Drops matches farther than an optional cosine-distance cutoff.
 *
 * <p>A null cutoff keeps every match. A distance equal to the cutoff is kept.
 * Lower distance is closer. The cutoff is not a probability, and this class
 * does not invent a confidence score. Order is unchanged.
 */
public final class CosineDistanceFilter {

    private CosineDistanceFilter() {
    }

    public static List<PreferenceMemoryMatch> apply(List<PreferenceMemoryMatch> matches, Double maxCosineDistance) {
        if (matches == null || matches.isEmpty()) {
            return List.of();
        }
        if (maxCosineDistance == null) {
            return List.copyOf(matches);
        }
        if (!Double.isFinite(maxCosineDistance) || maxCosineDistance < 0d || maxCosineDistance > 2d) {
            throw new IllegalArgumentException("max cosine distance must be between 0 and 2");
        }
        List<PreferenceMemoryMatch> kept = new ArrayList<>();
        for (PreferenceMemoryMatch match : matches) {
            if (Double.isFinite(match.cosineDistance()) && match.cosineDistance() <= maxCosineDistance) {
                kept.add(match);
            }
        }
        return List.copyOf(kept);
    }
}
