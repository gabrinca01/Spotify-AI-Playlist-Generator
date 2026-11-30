package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.playlist.Track;

import java.util.List;

/**
 * Outcome of validating an {@link AiTrackSelectionProposal} against session candidates.
 */
public record CandidateSelectionResult(
        List<Track> selectedTracks,
        int presentedCandidateCount,
        int proposedIdCount,
        int acceptedCount,
        int rejectedUnknownCount,
        int duplicateCount,
        int truncatedCount) {

    public CandidateSelectionResult {
        selectedTracks = selectedTracks == null ? List.of() : List.copyOf(selectedTracks);
    }

    public boolean isEmpty() {
        return selectedTracks.isEmpty();
    }
}
