package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.application.port.out.PreferenceRetrievalAvailabilityPort;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.springframework.stereotype.Component;

/**
 * Retrieval is a separate switch from the indexing worker. Enabling search does
 * not start a poll, and disabling search does not stop indexing.
 */
@Component
public class PreferenceRetrievalAvailabilityAdapter implements PreferenceRetrievalAvailabilityPort {

    private final PreferenceProperties preferences;

    public PreferenceRetrievalAvailabilityAdapter(PreferenceProperties preferences) {
        this.preferences = preferences;
    }

    @Override
    public boolean canSearch() {
        return preferences.getRetrieval().isEnabled();
    }
}
