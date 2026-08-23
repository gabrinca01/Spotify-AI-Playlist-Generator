package com.gabriele.spotifyai.infrastructure.monitoring;

import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Custom health indicator for OpenAI API connectivity.
 */
@FullApplicationOnly
@Component("openai")
public class OpenAiHealthIndicator implements HealthIndicator {

    @Override
    public Health health() {
        // TODO: verify OpenAI API key validity with minimal request
        return Health.up()
                .withDetail("status", "connectivity not yet implemented")
                .build();
    }
}
