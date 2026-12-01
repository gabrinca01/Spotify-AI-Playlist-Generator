package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("FakePreferenceEmbeddingAdapter")
class FakePreferenceEmbeddingAdapterTest {

    private final FakePreferenceEmbeddingAdapter adapter = new FakePreferenceEmbeddingAdapter();

    @Test
    @DisplayName("shouldReturnTheSame1536VectorForTheSameText")
    void shouldReturnTheSame1536VectorForTheSameText() {
        EmbeddingVector first = adapter.embed("I enjoy atmospheric music.");
        EmbeddingVector second = adapter.embed("I enjoy atmospheric music.");

        assertThat(first).isEqualTo(second);
        assertThat(first.dimensions()).isEqualTo(1536);
        assertThat(first.model()).isEqualTo("text-embedding-3-small");
        for (float value : first.values()) {
            assertThat(Float.isFinite(value)).isTrue();
        }
        assertThat(adapter.embed("I enjoy jazz.")).isNotEqualTo(first);
    }

    @Test
    @DisplayName("shouldRejectBlankText")
    void shouldRejectBlankText() {
        assertThatThrownBy(() -> adapter.embed(" "))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_INPUT");
    }
}
