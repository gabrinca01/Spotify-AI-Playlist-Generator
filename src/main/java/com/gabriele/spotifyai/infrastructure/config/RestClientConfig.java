package com.gabriele.spotifyai.infrastructure.config;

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
    public RestClient spotifyRestClient(SpotifyProperties spotifyProperties) {
        return RestClient.builder()
                .baseUrl(spotifyProperties.getApiBaseUrl())
                // TODO: add request interceptor for Bearer token injection
                // TODO: add response interceptor for rate limit header parsing
                .build();
    }
}
