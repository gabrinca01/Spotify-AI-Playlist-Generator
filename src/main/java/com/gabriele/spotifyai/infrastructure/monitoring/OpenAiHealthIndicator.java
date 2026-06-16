package com.gabriele.spotifyai.infrastructure.monitoring;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Custom health indicator for OpenAI API connectivity.
 */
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
