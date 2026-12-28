package com.gabriele.spotifyai.application.dto.result;

import java.util.List;

/**
 * Read-only snapshot of the intent used for one generation request.
 *
 * <p>Returned so clients can inspect what the extractor produced. It is not a
 * Spotify request and does not include tokens or catalog payloads.
 */
public record ExtractedIntentSummary(
        int schemaVersion,
        String title,
        String description,
        String concept,
        String occasion,
        List<String> genres,
        List<String> moods,
        List<String> artists,
        List<String> requiredArtists,
        List<String> preferredArtists,
        List<String> excludedArtists,
        List<String> requiredTracks,
        List<String> excludedTracks,
        List<String> inspirationTracks,
        List<String> albums,
        Integer yearStart,
        Integer yearEnd,
        Integer durationMinutes,
        String durationMode,
        int maxTracks,
        Integer minTracks,
        boolean exactTrackCount,
        Integer maxTrackDurationMinutes,
        String energy,
        String energyProgression,
        String popularityPreference,
        Boolean avoidExplicit,
        String instrumentalPreference,
        List<String> excludedVersions,
        List<String> preferredVersions,
        List<String> languages,
        Integer maxTracksPerArtist,
        Integer minTracksPerRequiredArtist,
        Boolean avoidConsecutiveSameArtist,
        String startWith,
        String endWith,
        String sequencingNotes,
        List<String> hardConstraints,
        List<String> softPreferences,
        List<String> inferredNotes,
        List<String> ambiguities,
        List<String> unsupportedCriteria,
        boolean clarificationNeeded,
        String clarificationQuestion) {
}
