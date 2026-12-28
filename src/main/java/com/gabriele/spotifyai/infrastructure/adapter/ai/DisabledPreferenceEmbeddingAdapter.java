package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Present only while the embedding client is off, so the application can start
 * without constructing an OpenAI client. Retrieval checks its own flag before
 * calling this port. Indexing does not load its service in that mode.
 */
@Component
@Profile("!test")
@ConditionalOnProperty(prefix = "app.preferences.embedding", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DisabledPreferenceEmbeddingAdapter implements PreferenceEmbeddingPort {

    @Override
    public EmbeddingVector embed(String text) {
        throw new IllegalStateException("Preference embedding is not enabled");
    }
}
