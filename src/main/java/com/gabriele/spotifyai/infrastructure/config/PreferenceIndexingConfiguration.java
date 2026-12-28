package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Clock and retry policy used by preference indexing. These beans do not open a
 * provider client and do not start the worker.
 */
@Configuration
public class PreferenceIndexingConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    IndexingRetryPolicy indexingRetryPolicy(PreferenceProperties preferences) {
        PreferenceProperties.Indexing indexing = preferences.getIndexing();
        return new IndexingRetryPolicy(
                indexing.getMaxAttempts(),
                indexing.getInitialRetryDelay(),
                indexing.getMaxRetryDelay());
    }
}
