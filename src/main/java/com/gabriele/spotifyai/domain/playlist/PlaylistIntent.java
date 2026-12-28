package com.gabriele.spotifyai.domain.playlist;

import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;
import lombok.Builder;
import lombok.Getter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Structured intent extracted from a natural language playlist request.
 *
 * <p>Represents the user's request, not a Spotify API payload. Search syntax is
 * produced later by application translators. Legacy fields remain so existing
 * planner, search and evaluation code continue to work.
 */
@Getter
@Builder
public class PlaylistIntent {

    public static final int SCHEMA_VERSION = 2;

    @Builder.Default
    private final int schemaVersion = SCHEMA_VERSION;

    private final String title;
    private final String description;
    private final String concept;
    private final String occasion;
    private final List<String> genres;
    private final List<String> moods;
    private final List<String> artists;
    private final List<String> requiredArtists;
    private final List<String> preferredArtists;
    private final List<String> excludedArtists;
    private final List<String> requiredTracks;
    private final List<String> excludedTracks;
    private final List<String> inspirationTracks;
    private final List<String> albums;
    private final YearRange yearRange;
    private final DurationConstraint durationConstraint;
    private final String durationMode;
    @Builder.Default
    private final int maxTracks = 10;
    private final Integer minTracks;
    private final boolean exactTrackCount;
    private final Integer maxTrackDurationMinutes;
    private final String energy;
    private final String energyProgression;
    private final String popularityPreference;
    private final Boolean avoidExplicit;
    private final String instrumentalPreference;
    private final List<String> excludedVersions;
    private final List<String> preferredVersions;
    private final List<String> languages;
    private final Integer maxTracksPerArtist;
    private final Integer minTracksPerRequiredArtist;
    private final Boolean avoidConsecutiveSameArtist;
    private final String startWith;
    private final String endWith;
    private final String sequencingNotes;
    private final List<String> hardConstraints;
    private final List<String> softPreferences;
    private final List<String> inferredNotes;
    private final List<String> ambiguities;
    private final List<String> unsupportedCriteria;
    private final boolean clarificationNeeded;
    private final String clarificationQuestion;
    private final String originalPrompt;

    /**
     * Validates that the intent contains enough information for generation.
     *
     * @throws IllegalArgumentException if intent is insufficient
     */
    public void validate() {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Playlist title is required");
        }
        if (clarificationNeeded) {
            if (clarificationQuestion == null || clarificationQuestion.isBlank()) {
                throw new IllegalArgumentException("Clarification is required but no question was provided");
            }
            return;
        }
        if (getArtists().isEmpty()
                && getGenres().isEmpty()
                && getMoods().isEmpty()
                && getRequiredTracks().isEmpty()
                && getAlbums().isEmpty()
                && getInspirationTracks().isEmpty()
                && yearRange == null
                && (concept == null || concept.isBlank())
                && (occasion == null || occasion.isBlank())) {
            throw new IllegalArgumentException(
                    "At least one search criterion is required (artist, genre, mood, track, album, year, concept, or occasion)");
        }
        if (maxTracks <= 0) {
            throw new IllegalArgumentException("maxTracks must be greater than zero");
        }
        if (minTracks != null && minTracks > maxTracks) {
            throw new IllegalArgumentException("minTracks cannot exceed maxTracks");
        }
        if (minTracksPerRequiredArtist != null && minTracksPerRequiredArtist > maxTracks) {
            throw new IllegalArgumentException("minTracksPerRequiredArtist cannot exceed maxTracks");
        }
        rejectOverlap(getRequiredArtists(), getExcludedArtists(), "artist");
        rejectOverlap(getPreferredArtists(), getExcludedArtists(), "artist");
        rejectOverlap(getRequiredTracks(), getExcludedTracks(), "track");
        rejectOverlap(getInspirationTracks(), getRequiredTracks(), "inspiration track");
    }

    public List<String> getGenres() {
        return copy(genres);
    }

    public List<String> getArtists() {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        names.addAll(copy(requiredArtists));
        names.addAll(copy(preferredArtists));
        names.addAll(copy(artists));
        return List.copyOf(names);
    }

    public List<String> getMoods() {
        return copy(moods);
    }

    public List<String> getRequiredArtists() {
        return copy(requiredArtists);
    }

    public List<String> getPreferredArtists() {
        return copy(preferredArtists);
    }

    public List<String> getExcludedArtists() {
        return copy(excludedArtists);
    }

    public List<String> getRequiredTracks() {
        return copy(requiredTracks);
    }

    public List<String> getExcludedTracks() {
        return copy(excludedTracks);
    }

    public List<String> getInspirationTracks() {
        return copy(inspirationTracks);
    }

    public List<String> getAlbums() {
        return copy(albums);
    }

    public List<String> getExcludedVersions() {
        return copy(excludedVersions);
    }

    public List<String> getPreferredVersions() {
        return copy(preferredVersions);
    }

    public List<String> getLanguages() {
        return copy(languages);
    }

    public List<String> getHardConstraints() {
        return copy(hardConstraints);
    }

    public List<String> getSoftPreferences() {
        return copy(softPreferences);
    }

    public List<String> getInferredNotes() {
        return copy(inferredNotes);
    }

    public List<String> getAmbiguities() {
        return copy(ambiguities);
    }

    public List<String> getUnsupportedCriteria() {
        return copy(unsupportedCriteria);
    }

    public boolean requiresExactTrackCount() {
        return exactTrackCount || (minTracks != null && minTracks.equals(maxTracks));
    }

    public PlaylistIntent merge(PlaylistIntent refinement) {
        Objects.requireNonNull(refinement, "Refinement must not be null");
        return this;
    }

    public PlaylistIntent withOriginalPrompt(String prompt) {
        return toBuilder().originalPrompt(prompt).build();
    }

    public PlaylistIntentBuilder toBuilder() {
        return PlaylistIntent.builder()
                .schemaVersion(schemaVersion)
                .title(title)
                .description(description)
                .concept(concept)
                .occasion(occasion)
                .genres(getGenres())
                .moods(getMoods())
                .artists(copy(artists))
                .requiredArtists(getRequiredArtists())
                .preferredArtists(getPreferredArtists())
                .excludedArtists(getExcludedArtists())
                .requiredTracks(getRequiredTracks())
                .excludedTracks(getExcludedTracks())
                .inspirationTracks(getInspirationTracks())
                .albums(getAlbums())
                .yearRange(yearRange)
                .durationConstraint(durationConstraint)
                .durationMode(durationMode)
                .maxTracks(maxTracks)
                .minTracks(minTracks)
                .exactTrackCount(exactTrackCount)
                .maxTrackDurationMinutes(maxTrackDurationMinutes)
                .energy(energy)
                .energyProgression(energyProgression)
                .popularityPreference(popularityPreference)
                .avoidExplicit(avoidExplicit)
                .instrumentalPreference(instrumentalPreference)
                .excludedVersions(getExcludedVersions())
                .preferredVersions(getPreferredVersions())
                .languages(getLanguages())
                .maxTracksPerArtist(maxTracksPerArtist)
                .minTracksPerRequiredArtist(minTracksPerRequiredArtist)
                .avoidConsecutiveSameArtist(avoidConsecutiveSameArtist)
                .startWith(startWith)
                .endWith(endWith)
                .sequencingNotes(sequencingNotes)
                .hardConstraints(getHardConstraints())
                .softPreferences(getSoftPreferences())
                .inferredNotes(getInferredNotes())
                .ambiguities(getAmbiguities())
                .unsupportedCriteria(getUnsupportedCriteria())
                .clarificationNeeded(clarificationNeeded)
                .clarificationQuestion(clarificationQuestion)
                .originalPrompt(originalPrompt);
    }

    private static List<String> copy(List<String> values) {
        return values == null ? List.of() : Collections.unmodifiableList(values);
    }

    private static void rejectOverlap(List<String> left, List<String> right, String label) {
        if (left.isEmpty() || right.isEmpty()) {
            return;
        }
        List<String> normalizedRight = right.stream().map(PlaylistIntent::normalize).toList();
        for (String value : left) {
            if (normalizedRight.contains(normalize(value))) {
                throw new IllegalArgumentException(
                        "Conflicting inclusion and exclusion for " + label + ": " + value);
            }
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    static List<String> clean(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                cleaned.add(value.trim());
            }
        }
        return List.copyOf(cleaned);
    }
}
