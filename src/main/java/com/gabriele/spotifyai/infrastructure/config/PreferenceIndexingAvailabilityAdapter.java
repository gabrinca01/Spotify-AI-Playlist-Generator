package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.application.port.out.PreferenceIndexingAvailabilityPort;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.springframework.stereotype.Component;

/**
 * Manual reindex is accepted only when the worker will run. The endpoint itself
 * does not start the embedding client.
 */
@Component
public class PreferenceIndexingAvailabilityAdapter implements PreferenceIndexingAvailabilityPort {

    private final PreferenceProperties preferences;

    public PreferenceIndexingAvailabilityAdapter(PreferenceProperties preferences) {
        this.preferences = preferences;
    }

    @Override
    public boolean canQueueReindex() {
        PreferenceProperties.Indexing indexing = preferences.getIndexing();
        return indexing.isEnabled() && indexing.isWorkerEnabled();
    }
}
