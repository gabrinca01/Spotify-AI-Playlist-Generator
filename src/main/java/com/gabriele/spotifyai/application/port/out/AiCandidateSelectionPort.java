package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.dto.tool.CandidateTrackView;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;

import java.util.List;

/**
 * Asks the LLM to rank/select among Spotify candidates already retrieved for this request.
 *
 * <p>This is an internal reasoning step — not a side-effecting Spotify tool.
 * Returned IDs are untrusted and must be validated against the candidate set by Java.
 */
public interface AiCandidateSelectionPort {

    /**
     * Proposes an ordered list of track IDs from {@code candidates}.
     *
     * @param userPrompt           original natural-language request
     * @param intent               high-level structured intent
     * @param candidates           compact candidates (already from Spotify this session)
     * @param requestedTrackCount  target playlist size
     * @param correlationId        request correlation id
     * @return untrusted structured selection (may be empty on soft failure)
     */
    AiTrackSelectionProposal proposeSelection(
            String userPrompt,
            PlaylistIntent intent,
            List<CandidateTrackView> candidates,
            int requestedTrackCount,
            String correlationId);
}
