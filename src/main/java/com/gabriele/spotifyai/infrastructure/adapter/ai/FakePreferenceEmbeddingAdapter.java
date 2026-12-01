package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Deterministic stand-in for {@link PreferenceEmbeddingPort}. The {@code test} profile
 * loads this bean so the application starts with no OpenAI key and no network call.
 *
 * <p>The vector is a hash of the text, spread across 1536 positions and scaled to a
 * unit length. The same sentence always produces the same numbers. Those numbers are
 * not semantic: two similar sentences are not guaranteed to land near each other.
 */
@Profile("test")
@Primary
@Component
public class FakePreferenceEmbeddingAdapter implements PreferenceEmbeddingPort {

    static final String MODEL = "text-embedding-3-small";
    static final int DIMENSIONS = 1536;

    @Override
    public EmbeddingVector embed(String text) {
        if (text == null || text.isBlank()) {
            throw PreferenceEmbeddingException.permanent("INVALID_INPUT", "Preference text must not be blank");
        }
        byte[] digest = sha256(text);
        float[] values = new float[DIMENSIONS];
        double sumOfSquares = 0d;
        for (int i = 0; i < values.length; i++) {
            int mixed = (digest[i % digest.length] & 0xff) ^ (i * 31);
            float value = (mixed / 255f) - 0.5f;
            values[i] = value;
            sumOfSquares += (double) value * value;
        }
        float norm = (float) Math.sqrt(sumOfSquares);
        for (int i = 0; i < values.length; i++) {
            values[i] = values[i] / norm;
        }
        return EmbeddingVector.of(MODEL, values, DIMENSIONS);
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required for the fake embedding", ex);
        }
    }
}
