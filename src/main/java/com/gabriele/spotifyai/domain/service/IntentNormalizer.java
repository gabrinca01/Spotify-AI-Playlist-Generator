package com.gabriele.spotifyai.domain.service;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.shared.YearRange;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Normalizes extracted intent without inventing new user requirements.
 *
 * <p>Decade phrases and durations are expected to arrive already structured from
 * extraction. This class cleans lists, derives hard-constraint summaries, and
 * records Spotify limitations that the request cannot reliably execute.
 */
public final class IntentNormalizer {

    private IntentNormalizer() {}

    public static PlaylistIntent normalize(PlaylistIntent intent) {
        if (intent == null) {
            throw new IllegalArgumentException("Intent is required");
        }
        List<String> unsupported = new ArrayList<>(intent.getUnsupportedCriteria());
        addUnsupportedIfPresent(unsupported, intent.getPopularityPreference(),
                "Popularity preference cannot be verified: Spotify track popularity is not available");
        addUnsupportedIfPresent(unsupported, intent.getEnergyProgression(),
                "Energy progression cannot be measured: audio features are unavailable");
        addUnsupportedIfPresent(unsupported, firstLanguage(intent),
                "Language cannot be verified from current Spotify track metadata");
        if ("require".equalsIgnoreCase(intent.getInstrumentalPreference())) {
            unsupported.add("Instrumental-only selection cannot be verified without audio features");
        }

        List<String> hard = new ArrayList<>(intent.getHardConstraints());
        if (intent.requiresExactTrackCount()) {
            addUnique(hard, "exactly " + intent.getMaxTracks() + " tracks");
        }
        if (intent.getYearRange() != null) {
            YearRange years = intent.getYearRange();
            addUnique(hard, "release years " + years.startYear() + "-" + years.endYear());
        }
        for (String artist : intent.getRequiredArtists()) {
            addUnique(hard, "include artist " + artist);
        }
        for (String artist : intent.getExcludedArtists()) {
            addUnique(hard, "exclude artist " + artist);
        }
        for (String track : intent.getRequiredTracks()) {
            addUnique(hard, "include track " + track);
        }
        for (String track : intent.getExcludedTracks()) {
            addUnique(hard, "exclude track " + track);
        }
        if (Boolean.TRUE.equals(intent.getAvoidExplicit())) {
            addUnique(hard, "no explicit tracks");
        }
        if (intent.getMaxTrackDurationMinutes() != null) {
            addUnique(hard, "no track longer than " + intent.getMaxTrackDurationMinutes() + " minutes");
        }
        if (intent.getMaxTracksPerArtist() != null) {
            addUnique(hard, "at most " + intent.getMaxTracksPerArtist() + " tracks per artist");
        }
        if (intent.getMinTracksPerRequiredArtist() != null && !intent.getRequiredArtists().isEmpty()) {
            addUnique(hard, "at least " + intent.getMinTracksPerRequiredArtist()
                    + " tracks from each required artist");
        }

        PlaylistIntent normalized = intent.toBuilder()
                .genres(dedupe(intent.getGenres()))
                .moods(dedupe(intent.getMoods()))
                .artists(dedupe(intent.getArtists()))
                .requiredArtists(dedupe(intent.getRequiredArtists()))
                .preferredArtists(dedupe(intent.getPreferredArtists()))
                .excludedArtists(dedupe(intent.getExcludedArtists()))
                .requiredTracks(dedupe(intent.getRequiredTracks()))
                .excludedTracks(dedupe(intent.getExcludedTracks()))
                .inspirationTracks(dedupe(intent.getInspirationTracks()))
                .albums(dedupe(intent.getAlbums()))
                .excludedVersions(dedupe(intent.getExcludedVersions()))
                .preferredVersions(dedupe(intent.getPreferredVersions()))
                .languages(dedupe(intent.getLanguages()))
                .hardConstraints(List.copyOf(hard))
                .unsupportedCriteria(dedupe(unsupported))
                .build();
        normalized.validate();
        return normalized;
    }

    private static void addUnsupportedIfPresent(List<String> unsupported, String value, String message) {
        if (value != null && !value.isBlank()) {
            addUnique(unsupported, message);
        }
    }

    private static String firstLanguage(PlaylistIntent intent) {
        return intent.getLanguages().isEmpty() ? null : intent.getLanguages().getFirst();
    }

    private static List<String> dedupe(List<String> values) {
        Set<String> seen = new LinkedHashSet<>();
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value == null || value.isBlank()) {
                continue;
            }
            String key = value.trim().toLowerCase(Locale.ROOT);
            if (seen.add(key)) {
                result.add(value.trim());
            }
        }
        return List.copyOf(result);
    }

    private static void addUnique(List<String> values, String candidate) {
        for (String value : values) {
            if (value.equalsIgnoreCase(candidate)) {
                return;
            }
        }
        values.add(candidate);
    }
}
