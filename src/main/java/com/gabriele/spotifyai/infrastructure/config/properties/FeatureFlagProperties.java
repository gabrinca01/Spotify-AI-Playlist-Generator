package com.gabriele.spotifyai.infrastructure.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Feature flag configuration for gradual rollout and kill switches.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.feature-flags")
public class FeatureFlagProperties {

    private boolean aiRefinementEnabled = true;
    private boolean conversationalHistoryEnabled = true;
}
