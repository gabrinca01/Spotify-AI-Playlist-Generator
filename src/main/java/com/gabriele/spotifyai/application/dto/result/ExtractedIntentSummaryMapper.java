package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;

/**
 * Copies a validated {@link PlaylistIntent} into the generation result snapshot.
 */
public final class ExtractedIntentSummaryMapper {

    private ExtractedIntentSummaryMapper() {}

    public static ExtractedIntentSummary from(PlaylistIntent intent) {
        if (intent == null) {
            return null;
        }
        return new ExtractedIntentSummary(
                intent.getSchemaVersion(),
                intent.getTitle(),
                intent.getDescription(),
                intent.getConcept(),
                intent.getOccasion(),
                intent.getGenres(),
                intent.getMoods(),
                intent.getArtists(),
                intent.getRequiredArtists(),
                intent.getPreferredArtists(),
                intent.getExcludedArtists(),
                intent.getRequiredTracks(),
                intent.getExcludedTracks(),
                intent.getInspirationTracks(),
                intent.getAlbums(),
                intent.getYearRange() == null ? null : intent.getYearRange().startYear(),
                intent.getYearRange() == null ? null : intent.getYearRange().endYear(),
                intent.getDurationConstraint() == null ? null : intent.getDurationConstraint().minutes(),
                intent.getDurationMode(),
                intent.getMaxTracks(),
                intent.getMinTracks(),
                intent.requiresExactTrackCount(),
                intent.getMaxTrackDurationMinutes(),
                intent.getEnergy(),
                intent.getEnergyProgression(),
                intent.getPopularityPreference(),
                intent.getAvoidExplicit(),
                intent.getInstrumentalPreference(),
                intent.getExcludedVersions(),
                intent.getPreferredVersions(),
                intent.getLanguages(),
                intent.getMaxTracksPerArtist(),
                intent.getMinTracksPerRequiredArtist(),
                intent.getAvoidConsecutiveSameArtist(),
                intent.getStartWith(),
                intent.getEndWith(),
                intent.getSequencingNotes(),
                intent.getHardConstraints(),
                intent.getSoftPreferences(),
                intent.getInferredNotes(),
                intent.getAmbiguities(),
                intent.getUnsupportedCriteria(),
                intent.isClarificationNeeded(),
                intent.getClarificationQuestion());
    }
}
