package com.gabriele.spotifyai.infrastructure.monitoring;

import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Custom health indicator for Spotify API connectivity.
 *
 * <p>Registered at /actuator/health/spotify for Kubernetes readiness probes.
 */
@Component("spotify")
public class SpotifyHealthIndicator implements HealthIndicator {

    @Override
    public Health health() {
        // TODO: perform lightweight Spotify API ping (e.g. GET /v1/me with service token)
        return Health.up()
                .withDetail("status", "connectivity not yet implemented")
                .build();
    }
}
