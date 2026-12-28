package com.gabriele.spotifyai.application.preference;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Cosine distance filter")
class CosineDistanceFilterTest {

    @Test
    @DisplayName("shouldAcceptADistanceBelowTheCutoff")
    void shouldAcceptADistanceBelowTheCutoff() {
        PreferenceMemoryMatch match = match(0.39d);

        assertThat(CosineDistanceFilter.apply(List.of(match), 0.40d)).containsExactly(match);
    }

    @Test
    @DisplayName("shouldAcceptADistanceEqualToTheCutoff")
    void shouldAcceptADistanceEqualToTheCutoff() {
        PreferenceMemoryMatch match = match(0.40d);

        assertThat(CosineDistanceFilter.apply(List.of(match), 0.40d)).containsExactly(match);
    }

    @Test
    @DisplayName("shouldRejectADistanceAboveTheCutoff")
    void shouldRejectADistanceAboveTheCutoff() {
        assertThat(CosineDistanceFilter.apply(List.of(match(0.41d)), 0.40d)).isEmpty();
    }

    @Test
    @DisplayName("shouldReturnAnEmptyListWhenEveryDistanceIsTooFar")
    void shouldReturnAnEmptyListWhenEveryDistanceIsTooFar() {
        assertThat(CosineDistanceFilter.apply(List.of(match(0.80d), match(1.50d)), 0.40d)).isEmpty();
    }

    @Test
    @DisplayName("shouldKeepEveryMatchWhenTheCutoffIsUnset")
    void shouldKeepEveryMatchWhenTheCutoffIsUnset() {
        List<PreferenceMemoryMatch> matches = List.of(match(0.10d), match(1.90d));

        assertThat(CosineDistanceFilter.apply(matches, null)).containsExactlyElementsOf(matches);
    }

    @Test
    @DisplayName("shouldRejectACutoffOutsideZeroToTwo")
    void shouldRejectACutoffOutsideZeroToTwo() {
        assertThatThrownBy(() -> CosineDistanceFilter.apply(List.of(match(0.1d)), -0.01d))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CosineDistanceFilter.apply(List.of(match(0.1d)), 2.01d))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("shouldPreserveRetrievalOrder")
    void shouldPreserveRetrievalOrder() {
        PreferenceMemoryMatch first = match(0.10d);
        PreferenceMemoryMatch skipped = match(0.90d);
        PreferenceMemoryMatch second = match(0.40d);

        assertThat(CosineDistanceFilter.apply(List.of(first, skipped, second), 0.40d))
                .containsExactly(first, second);
    }

    private static PreferenceMemoryMatch match(double distance) {
        return new PreferenceMemoryMatch(
                PreferenceMemoryId.generate(), "I enjoy energetic music when exercising.",
                PreferenceOrigin.ONBOARDING, distance);
    }
}
