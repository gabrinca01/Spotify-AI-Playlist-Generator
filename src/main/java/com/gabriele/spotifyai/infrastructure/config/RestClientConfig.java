package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyRateLimitInterceptor;
import com.gabriele.spotifyai.infrastructure.config.properties.SpotifyProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * RestClient configuration for external API adapters.
 */
@Configuration
public class RestClientConfig {

    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    /**
     * Spotify Web API client with rate-limit handling per Retry-After guidance.
     *
     * <p>Bearer token is set per-request in adapters — not globally — to support token refresh.
     */
    @Bean
    public RestClient spotifyRestClient(
            SpotifyProperties spotifyProperties,
            SpotifyRateLimitInterceptor rateLimitInterceptor) {
        return RestClient.builder()
                .baseUrl(spotifyProperties.getApiBaseUrl())
                .requestInterceptor(rateLimitInterceptor)
                // TODO: add response error handler using SpotifyApiErrorHandler
                .build();
    }
}
