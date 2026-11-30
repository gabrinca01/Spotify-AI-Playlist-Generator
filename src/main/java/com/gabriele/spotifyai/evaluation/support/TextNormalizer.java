package com.gabriele.spotifyai.evaluation.support;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Conservative normalization for string comparisons.
 *
 * <p>Lowercases and collapses whitespace. Does <strong>not</strong> stem words or equate
 * unrelated synonyms (e.g. "rock" ≠ "metal").
 */
public final class TextNormalizer {

    private TextNormalizer() {
    }

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    public static boolean equalsNormalized(String left, String right) {
        return normalize(left).equals(normalize(right));
    }

    public static List<String> normalizeAll(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(values.size());
        for (String value : values) {
            String n = normalize(value);
            if (!n.isEmpty()) {
                out.add(n);
            }
        }
        return List.copyOf(out);
    }

    public static Set<String> normalizeSet(List<String> values) {
        return new LinkedHashSet<>(normalizeAll(values));
    }
}
