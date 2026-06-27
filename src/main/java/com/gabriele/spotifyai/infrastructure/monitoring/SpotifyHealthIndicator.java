package com.gabriele.spotifyai.infrastructure.monitoring;

import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Custom health indicator for Spotify API connectivity.
 *
 * <p>Registered at /actuator/health/spotify for Kubernetes readiness probes.
 */
@FullApplicationOnly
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
