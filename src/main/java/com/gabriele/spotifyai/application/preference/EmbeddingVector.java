package com.gabriele.spotifyai.application.preference;

import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;

import java.util.Arrays;

/**
 * A fixed-length embedding of one confirmed preference.
 *
 * <p>This is an application value, not a domain entity. The domain stores the sentence
 * the user wrote. The numbers are a derived index and can be rebuilt from that sentence.
 * Callers outside this class see a copy of the array, so a later mutation cannot change
 * a vector that has already been accepted.
 */
public final class EmbeddingVector {

    private final String model;
    private final float[] values;

    private EmbeddingVector(String model, float[] values) {
        this.model = model;
        this.values = values;
    }

    /**
     * Accepts a provider result only when it matches the configured model shape.
     *
     * @param model               provider model id that produced the numbers
     * @param values              raw provider output; copied, never stored as-is
     * @param expectedDimensions  length required by the vector column
     * @return a validated vector
     */
    public static EmbeddingVector of(String model, float[] values, int expectedDimensions) {
        if (model == null || model.isBlank()) {
            throw PreferenceEmbeddingException.permanent(
                    "INVALID_RESPONSE", "Embedding model id is missing");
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
