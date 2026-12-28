package com.gabriele.spotifyai.application.preference;

import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;

import java.util.Arrays;

/**
 * An embedding of one confirmed preference.
 *
 * <p>This is an application value, not a domain entity. The domain stores the sentence
 * the user wrote. The numbers are a derived index and can be rebuilt from that sentence.
 * Different models may use different lengths. The length that was declared has to be
 * the length that arrived: nothing is truncated or padded. Callers outside this class
 * see a copy of the array, so a later mutation cannot change a vector that has already
 * been accepted.
 */
public final class EmbeddingVector {

    /** Matches {@code preference_memory_embeddings.embedding_model}. */
    public static final int MAX_MODEL_LENGTH = 64;

    private final String model;
    private final float[] values;

    private EmbeddingVector(String model, float[] values) {
        this.model = model;
        this.values = values;
    }

    /**
     * Accepts a provider result only when the numbers match the declared shape.
     *
     * @param model               provider model id that produced the numbers
     * @param values              raw provider output; copied, never stored as-is
     * @param expectedDimensions  length the caller expects; must equal {@code values.length}
     * @return a validated vector
     */
    public static EmbeddingVector of(String model, float[] values, int expectedDimensions) {
        if (model == null || model.isBlank() || !model.equals(model.trim()) || model.length() > MAX_MODEL_LENGTH) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Embedding model id is missing or longer than " + MAX_MODEL_LENGTH);
        }
        if (expectedDimensions < 1) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Embedding dimensions must be positive");
        }
        if (values == null || values.length == 0) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Embedding provider returned an empty vector");
        }
        if (values.length != expectedDimensions) {
            throw PreferenceEmbeddingException.permanent(
                    "DIMENSION_MISMATCH",
                    "Embedding length " + values.length + " does not match " + expectedDimensions);
        }
        float[] copy = Arrays.copyOf(values, values.length);
        for (float value : copy) {
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                throw PreferenceEmbeddingException.permanent(
                        "INVALID_RESPONSE", "Embedding provider returned a non-finite value");
            }
        }
        return new EmbeddingVector(model, copy);
    }

    public String model() {
        return model;
    }

    public int dimensions() {
        return values.length;
    }

    public float[] values() {
        return Arrays.copyOf(values, values.length);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof EmbeddingVector vector)) {
            return false;
        }
        return model.equals(vector.model) && Arrays.equals(values, vector.values);
    }

    @Override
    public int hashCode() {
        return 31 * model.hashCode() + Arrays.hashCode(values);
    }

    @Override
    public String toString() {
        return "EmbeddingVector{model=" + model + ", dimensions=" + values.length + "}";
    }
}
