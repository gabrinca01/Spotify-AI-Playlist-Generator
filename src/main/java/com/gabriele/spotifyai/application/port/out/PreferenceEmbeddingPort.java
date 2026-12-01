package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.application.preference.EmbeddingVector;

/**
 * Turns one confirmed preference sentence into an embedding.
 *
 * <p>The application depends on this port, not on Spring AI or OpenAI. The only text
 * that may be passed here is user-authored preference content. Spotify metadata,
 * listening history, feedback comments, and unconfirmed suggestions stay out.
 */
public interface PreferenceEmbeddingPort {

    /**
     * @param text confirmed preference content
     * @return a validated vector for the configured model
     */
    EmbeddingVector embed(String text);
}
