package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;

/**
 * Outbound port for AI intent extraction from natural language.
 *
 * <p>Implemented by OpenAI adapter in infrastructure layer.
 * Returns structured {@link PlaylistIntent} — never free-form text.
 */
public interface AiClientPort {

    /**
     * Extracts structured playlist intent from a natural language prompt.
     *
     * @param prompt        the user's natural language request
     * @param promptVersion the prompt template version to use
     * @return structured playlist intent
     */
    PlaylistIntent extractIntent(String prompt, String promptVersion);

    /**
     * Extracts intent using the configured prompt version.
     *
     * @param prompt the user's natural language request
     * @return structured playlist intent
     */
    default PlaylistIntent extractIntent(String prompt) {
        return extractIntent(prompt, null);
    }

    /**
     * Extracts refinement intent from a conversational follow-up.
     *
     * @param existingContext summary of current playlist state
     * @param refinementPrompt the follow-up prompt
     * @param promptVersion the prompt template version
     * @return structured refinement intent
     */
    PlaylistIntent extractRefinementIntent(
            String existingContext, String refinementPrompt, String promptVersion);
}
