package com.gabriele.spotifyai.application.dto.result;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Untrusted structured AI proposal of track IDs to include in the playlist.
 *
 * <p>IDs must be validated against the session candidate set before use.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AiTrackSelectionProposal(
        List<String> selectedTrackIds) {

    public AiTrackSelectionProposal {
        selectedTrackIds = selectedTrackIds == null ? List.of() : List.copyOf(selectedTrackIds);
    }
}
