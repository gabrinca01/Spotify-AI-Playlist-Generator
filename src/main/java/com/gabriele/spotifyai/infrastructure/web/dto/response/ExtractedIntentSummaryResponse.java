package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * API view of the intent extracted for one playlist generation request.
 */
@Schema(description = "Extracted playlist intent")
public record ExtractedIntentSummaryResponse(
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
