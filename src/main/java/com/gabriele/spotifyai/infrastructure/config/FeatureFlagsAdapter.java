package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.application.port.out.FeatureFlagsPort;
import com.gabriele.spotifyai.infrastructure.config.properties.FeatureFlagProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Adapts {@link FeatureFlagProperties} to the application {@link FeatureFlagsPort}.
 */
@Component
@RequiredArgsConstructor
public class FeatureFlagsAdapter implements FeatureFlagsPort {

    private final FeatureFlagProperties featureFlagProperties;

    @Override
    public boolean isAiRefinementEnabled() {
        return featureFlagProperties.isAiRefinementEnabled();
    }

    @Override
    public boolean isConversationalHistoryEnabled() {
        return featureFlagProperties.isConversationalHistoryEnabled();
    }
}
