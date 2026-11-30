package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.dto.result.PlaylistPlanningResult;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.UserId;

/**
 * Asks the LLM which exposed operations to use, then executes them through the dispatcher.
 *
 * <p>The planner never receives an HTTP client. Tool arguments are validated and
 * executed by the application.
 */
public interface AiPlannerPort {

    /**
     * Runs bounded tool-calling (search, create playlist, add tracks).
     *
     * @param prompt         original user prompt
     * @param intent         high-level structured request
     * @param ownerId        authenticated application user (never from the LLM)
     * @param token          authenticated user's Spotify token (never from the LLM)
     * @param correlationId  request correlation id
     * @return tool-created playlist if the model finished the workflow, plus search candidates
     */
    PlaylistPlanningResult planPlaylist(
            String prompt,
            PlaylistIntent intent,
            UserId ownerId,
            OAuthToken token,
            String correlationId);
}
