package com.gabriele.spotifyai.domain.preference;

import java.time.Year;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Structured, user-declared music preferences.
 *
 * <p>Values are normalized on construction (trimmed, lowercased, deduplicated) so that
 * equality and storage do not depend on how the user typed them. Error messages never
 * echo the submitted values because preference text is personal data.
 *
 * @param preferredGenres  genres the user likes
 * @param preferredDecades decades as their first year (e.g. {@code 1990})
 * @param preferredMoods   moods the user likes
 * @param energy           preferred energy, or {@code null} for no preference
 * @param instrumental     attitude towards instrumental tracks, or {@code null}
 * @param explicitContent  attitude towards explicit lyrics, or {@code null}
 */
public record StructuredPreferences(
        List<String> preferredGenres,
        List<Integer> preferredDecades,
        List<String> preferredMoods,
        EnergyLevel energy,
        InstrumentalPreference instrumental,
        ExplicitContentPreference explicitContent) {

    public static final int MAX_GENRES = 10;
    public static final int MAX_MOODS = 10;
    public static final int MAX_DECADES = 8;
    public static final int MAX_LABEL_LENGTH = 40;
    public static final int MIN_DECADE = 1900;

    public StructuredPreferences {
        preferredGenres = normalizeLabels("preferredGenres", preferredGenres, MAX_GENRES);
        preferredMoods = normalizeLabels("preferredMoods", preferredMoods, MAX_MOODS);
        preferredDecades = normalizeDecades(preferredDecades);
    }

    /**
     * Returns preferences with nothing selected.
     *
     * @return empty preferences
     */
    public static StructuredPreferences empty() {
        return new StructuredPreferences(List.of(), List.of(), List.of(), null, null, null);
    }

    private static List<String> normalizeLabels(String field, List<String> values, int maxItems) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String value : values) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(field + " must not contain blank values");
            }
            String label = value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
            if (label.length() > MAX_LABEL_LENGTH) {
                throw new IllegalArgumentException(
                        field + " values must be at most " + MAX_LABEL_LENGTH + " characters");
            }
            normalized.add(label);
        }
        if (normalized.size() > maxItems) {
            throw new IllegalArgumentException(field + " must contain at most " + maxItems + " values");
        }
        return List.copyOf(normalized);
    }

    private static List<Integer> normalizeDecades(List<Integer> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        int currentDecade = (Year.now().getValue() / 10) * 10;
        Set<Integer> normalized = new TreeSet<>();
        for (Integer decade : values) {
            if (decade == null || decade % 10 != 0 || decade < MIN_DECADE || decade > currentDecade) {
                throw new IllegalArgumentException(
                        "preferredDecades must be multiples of 10 between " + MIN_DECADE + " and " + currentDecade);
            }
            normalized.add(decade);
        }
        if (normalized.size() > MAX_DECADES) {
            throw new IllegalArgumentException("preferredDecades must contain at most " + MAX_DECADES + " values");
        }
        return List.copyOf(normalized);
    }
}
