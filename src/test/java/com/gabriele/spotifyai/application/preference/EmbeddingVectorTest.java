package com.gabriele.spotifyai.application.preference;

import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("EmbeddingVector")
class EmbeddingVectorTest {

    @Test
    @DisplayName("shouldAcceptAVectorOfTheConfiguredLength")
    void shouldAcceptAVectorOfTheConfiguredLength() {
        float[] raw = filled(1536, 0.25f);

        EmbeddingVector vector = EmbeddingVector.of("text-embedding-3-small", raw, 1536);

        assertThat(vector.model()).isEqualTo("text-embedding-3-small");
        assertThat(vector.dimensions()).isEqualTo(1536);
        EmbeddingVector local = EmbeddingVector.of("bge-m3", filled(1024, 0.5f), 1024);
        assertThat(local.dimensions()).isEqualTo(1024);
        assertThat(local.values()).hasSize(1024);
        assertThat(vector.values()).containsExactly(raw);
        raw[0] = 9f;
        assertThat(vector.values()[0]).isEqualTo(0.25f);
        assertThat(vector.toString()).doesNotContain("0.25");
    }

    @Test
    @DisplayName("shouldRejectAnEmptyVector")
    void shouldRejectAnEmptyVector() {
        assertThatThrownBy(() -> EmbeddingVector.of("text-embedding-3-small", new float[0], 1536))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESPONSE")
                .hasFieldOrPropertyWithValue("permanent", true);
        assertThatThrownBy(() -> EmbeddingVector.of("text-embedding-3-small", null, 1536))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESPONSE");
    }

    @Test
    @DisplayName("shouldRejectTheWrongDimension")
    void shouldRejectTheWrongDimension() {
        assertThatThrownBy(() -> EmbeddingVector.of("text-embedding-3-small", filled(3, 0.1f), 0))
                .isInstanceOf(PreferenceEmbeddingException.class);
        assertThatThrownBy(() -> EmbeddingVector.of("text-embedding-3-small", filled(3, 0.1f), 1536))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DIMENSION_MISMATCH")
                .hasFieldOrPropertyWithValue("permanent", true);
    }

    @Test
    @DisplayName("shouldRejectNaNAndInfinities")
    void shouldRejectNaNAndInfinities() {
        float[] nan = filled(1536, 0.1f);
        nan[10] = Float.NaN;
        float[] positive = filled(1536, 0.1f);
        positive[2] = Float.POSITIVE_INFINITY;
        float[] negative = filled(1536, 0.1f);
        negative[2] = Float.NEGATIVE_INFINITY;

        assertThatThrownBy(() -> EmbeddingVector.of("text-embedding-3-small", nan, 1536))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_RESPONSE");
        assertThatThrownBy(() -> EmbeddingVector.of("text-embedding-3-small", positive, 1536))
                .isInstanceOf(PreferenceEmbeddingException.class);
        assertThatThrownBy(() -> EmbeddingVector.of("text-embedding-3-small", negative, 1536))
                .isInstanceOf(PreferenceEmbeddingException.class);
    }

    private static float[] filled(int length, float value) {
        float[] values = new float[length];
        java.util.Arrays.fill(values, value);
        return values;
    }
}
