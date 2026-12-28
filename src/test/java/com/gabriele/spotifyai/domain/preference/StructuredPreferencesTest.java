package com.gabriele.spotifyai.domain.preference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("StructuredPreferences")
class StructuredPreferencesTest {

    @Test
    @DisplayName("shouldNormalizeAndDeduplicateLabels")
    void shouldNormalizeAndDeduplicateLabels() {
        var preferences = new StructuredPreferences(
                List.of("  Indie   Rock ", "indie rock", "Jazz"),
                List.of(2000, 1990, 2000),
                null,
                EnergyLevel.MEDIUM,
                null,
                null);

        assertThat(preferences.preferredGenres()).containsExactly("indie rock", "jazz");
        assertThat(preferences.preferredDecades()).containsExactly(1990, 2000);
        assertThat(preferences.preferredMoods()).isEmpty();
    }

    @Test
    @DisplayName("shouldRejectDecadesThatAreNotMultiplesOfTen")
    void shouldRejectDecadesThatAreNotMultiplesOfTen() {
        assertThatThrownBy(() -> new StructuredPreferences(null, List.of(1995), null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("preferredDecades");
    }

    @Test
    @DisplayName("shouldRejectTooManyGenresWithoutEchoingValues")
    void shouldRejectTooManyGenresWithoutEchoingValues() {
        List<String> genres = java.util.stream.IntStream.range(0, StructuredPreferences.MAX_GENRES + 1)
                .mapToObj(i -> "secret-genre-" + i)
                .toList();

        assertThatThrownBy(() -> new StructuredPreferences(genres, null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("secret-genre");
    }

    @Test
    @DisplayName("shouldRejectBlankLabels")
    void shouldRejectBlankLabels() {
        assertThatThrownBy(() -> new StructuredPreferences(
                Collections.singletonList(" "), null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
