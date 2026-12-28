package com.gabriele.spotifyai.application.preference;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CombinedAbstentionFilter")
class CombinedAbstentionFilterTest {

    @Test
    @DisplayName("shouldKeepCandidatesThatPassDistanceAndScore")
    void shouldKeepCandidatesThatPassDistanceAndScore() {
        PreferenceMemoryId keepId = PreferenceMemoryId.generate();
        PreferenceMemoryId dropDistance = PreferenceMemoryId.generate();
        PreferenceMemoryId dropScore = PreferenceMemoryId.generate();
        List<PreferenceMemoryMatch> candidates = List.of(
                match(keepId, 0.20d),
                match(dropDistance, 0.90d),
                match(dropScore, 0.25d));
        List<RerankedMemory> scores = List.of(
                new RerankedMemory(keepId.value().toString(), 0.40d, 1),
                new RerankedMemory(dropDistance.value().toString(), 0.90d, 2),
                new RerankedMemory(dropScore.value().toString(), -0.50d, 3));

        List<PreferenceMemoryMatch> kept = CombinedAbstentionFilter.apply(
                candidates, scores, 0.40d, 0.0d, 5);

        assertThat(kept).extracting(match -> match.memoryId()).containsExactly(keepId);
    }

    private static PreferenceMemoryMatch match(PreferenceMemoryId id, double distance) {
        return new PreferenceMemoryMatch(
                id, "I prefer energetic music when exercising.", PreferenceOrigin.EXPLICIT_FEEDBACK, distance);
    }
}
