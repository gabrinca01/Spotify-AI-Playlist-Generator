package com.gabriele.spotifyai.application.preference;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Experimental joint abstention: keep candidates that pass both a cosine-distance
 * ceiling and a cross-encoder score floor, then order by score descending.
 *
 * <p>Thresholds are configuration inputs. This class does not choose Milestone 5 values.
 */
public final class CombinedAbstentionFilter {

    private CombinedAbstentionFilter() {
    }

    public static List<PreferenceMemoryMatch> apply(
            List<PreferenceMemoryMatch> candidates,
            List<RerankedMemory> scores,
            double maxDistance,
            double minScore,
            int limit) {
        if (candidates == null || candidates.isEmpty() || scores == null || scores.isEmpty()) {
            return List.of();
        }
        if (!Double.isFinite(maxDistance) || !Double.isFinite(minScore) || limit < 1) {
            return List.of();
        }
        Map<String, Double> byId = new HashMap<>();
        for (RerankedMemory scored : scores) {
            if (scored == null || scored.memoryId() == null || scored.memoryId().isBlank()) {
                continue;
            }
            double value = scored.score();
            if (!Double.isFinite(value)) {
                continue;
            }
            byId.put(scored.memoryId(), value);
        }
        List<PreferenceMemoryMatch> kept = new ArrayList<>();
        for (PreferenceMemoryMatch match : candidates) {
            if (match == null || match.memoryId() == null) {
                continue;
            }
            if (!Double.isFinite(match.cosineDistance()) || match.cosineDistance() > maxDistance) {
                continue;
            }
            String id = match.memoryId().value().toString();
            Double score = byId.get(id);
            if (score == null || score < minScore) {
                continue;
            }
            kept.add(match);
        }
        kept.sort(Comparator
                .comparingDouble((PreferenceMemoryMatch m) -> byId.get(m.memoryId().value().toString()))
                .reversed()
                .thenComparingDouble(PreferenceMemoryMatch::cosineDistance));
        if (kept.size() <= limit) {
            return List.copyOf(kept);
        }
        return List.copyOf(kept.subList(0, limit));
    }
}
