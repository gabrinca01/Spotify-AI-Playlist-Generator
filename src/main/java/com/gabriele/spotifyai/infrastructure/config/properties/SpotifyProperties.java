package com.gabriele.spotifyai.infrastructure.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Type-safe configuration for Spotify API integration.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.spotify")
public class SpotifyProperties {

    private String apiBaseUrl = "https://api.spotify.com/v1";
    private int maxRetries = 3;
    private long retryBackoffMs = 1000;
    private long rateLimitBufferMs = 500;
}
