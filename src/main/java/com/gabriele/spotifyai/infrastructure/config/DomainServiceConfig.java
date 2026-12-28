package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.application.search.SearchExecutionSettings;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
import com.gabriele.spotifyai.infrastructure.config.properties.SearchProperties;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Domain service bean registration.
 *
 * <p>Domain services are registered here to keep the domain layer
 * free of Spring annotations while still being injectable.
 */
@Configuration
@FullApplicationOnly
public class DomainServiceConfig {

    @Bean
    public PlaylistCompositionService playlistCompositionService() {
        return new PlaylistCompositionService();
    }

    @Bean
    public SearchExecutionSettings searchExecutionSettings(SearchProperties searchProperties) {
        return searchProperties.toSettings();
    }
}
