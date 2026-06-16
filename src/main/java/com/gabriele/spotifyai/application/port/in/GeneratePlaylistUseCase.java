package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;

/**
 * Inbound port for the playlist generation use case.
 *
 * <p>Orchestrates: AI intent extraction → Spotify search → playlist creation.
 * Called by REST controllers; implemented by application services.
 */
public interface GeneratePlaylistUseCase {

    /**
     * Generates a Spotify playlist from a natural language request.
     *
     * @param command the generation command with prompt and user context
     * @return the generation result including playlist metadata
     */
    PlaylistGenerationResult generate(GeneratePlaylistCommand command);
}
