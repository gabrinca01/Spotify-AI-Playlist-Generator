package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.command.RefinePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;

/**
 * Inbound port for conversational playlist refinement.
 *
 * <p>Accepts follow-up prompts to modify an existing playlist,
 * e.g. "remove slow songs" or "add more 90s tracks".
 */
public interface RefinePlaylistUseCase {

    /**
     * Refines an existing playlist based on a conversational prompt.
     *
     * @param command the refinement command
     * @return the updated playlist result
     */
    PlaylistGenerationResult refine(RefinePlaylistCommand command);
}
