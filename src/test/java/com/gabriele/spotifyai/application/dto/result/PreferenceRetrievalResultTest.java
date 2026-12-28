package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("PreferenceRetrievalResult")
class PreferenceRetrievalResultTest {

    @Test
    @DisplayName("shouldDistinguishFoundNoneAndUnavailable")
    void shouldDistinguishFoundNoneAndUnavailable() {
        PreferenceMemoryMatch match = new PreferenceMemoryMatch(
                PreferenceMemoryId.generate(),
                "I prefer energetic music when exercising.",
                PreferenceOrigin.EXPLICIT_FEEDBACK,
                0.1d);
        PreferenceRetrievalResult.RetrievalTiming timing = PreferenceRetrievalResult.RetrievalTiming.empty();

        PreferenceRetrievalResult found = PreferenceRetrievalResult.found("embedding-only-v1", List.of(match), timing);
        PreferenceRetrievalResult none = PreferenceRetrievalResult.none("embedding-only-v1", timing);
        PreferenceRetrievalResult unavailable = PreferenceRetrievalResult.unavailable(
                "embedding-only-v1", "TIMEOUT", "Embedding provider failed", timing);

        assertThat(found.successful()).isTrue();
        assertThat(none.successful()).isTrue();
        assertThat(unavailable.successful()).isFalse();
        assertThat(unavailable.failureCode()).isEqualTo("TIMEOUT");
        assertThatThrownBy(() -> PreferenceRetrievalResult.found("embedding-only-v1", List.of(), timing))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PreferenceRetrievalResult.none("embedding-only-v1", timing)
                .matches().add(match)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(Duration.ZERO).isEqualTo(timing.total());
    }
}
