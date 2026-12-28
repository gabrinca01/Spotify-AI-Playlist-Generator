package com.gabriele.spotifyai.application.preference;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;

/**
 * SHA-256 of the canonical preference sentence, as 64 lowercase hex characters.
 *
 * <p>The hash is of the stored text, not of the vector. A later edit can compare it
 * with the hash stored beside the embedding.
 */
public final class PreferenceContentHasher {

    private PreferenceContentHasher() {
    }

    /**
     * @param canonicalText preference text as stored, already normalized
     * @return 64 lowercase hexadecimal characters
     */
    public static String sha256Hex(String canonicalText) {
        Objects.requireNonNull(canonicalText, "canonicalText");
        byte[] digest = digest(canonicalText);
        StringBuilder hex = new StringBuilder(digest.length * 2);
        for (byte value : digest) {
            hex.append(Character.forDigit((value >> 4) & 0xf, 16));
            hex.append(Character.forDigit(value & 0xf, 16));
        }
        return hex.toString();
    }

    private static byte[] digest(String canonicalText) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(canonicalText.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
