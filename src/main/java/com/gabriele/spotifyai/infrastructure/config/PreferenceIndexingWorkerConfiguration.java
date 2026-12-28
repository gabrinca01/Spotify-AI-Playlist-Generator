package com.gabriele.spotifyai.infrastructure.config;

import com.gabriele.spotifyai.application.port.in.IndexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingMetricsPort;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingQueuePort;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.service.PreferenceMemoryIndexingWorker;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import java.time.Clock;
import java.time.Duration;

/**
 * Starts the preference indexing poll only when indexing and the worker are both
 * turned on. Scheduling stays off otherwise, so a normal local run does not poll
 * and does not construct the OpenAI embedding client.
 */
@Configuration
@EnableScheduling
@Profile("!test")
@ConditionalOnProperty(prefix = "app.preferences.indexing", name = {"enabled", "worker-enabled"}, havingValue = "true")
public class PreferenceIndexingWorkerConfiguration {

    @Bean
    PreferenceMemoryIndexingWorker preferenceMemoryIndexingWorker(
            PreferenceIndexingQueuePort queue,
            IndexPreferenceMemoryUseCase indexing,
            IndexingRetryPolicy retryPolicy,
            Clock clock,
            PreferenceIndexingMetricsPort metrics,
            PreferenceProperties preferences) {
        PreferenceProperties.Indexing settings = preferences.getIndexing();
        return new PreferenceMemoryIndexingWorker(
                queue,
                indexing,
                retryPolicy,
                clock,
                metrics,
                true,
                settings.getBatchSize(),
                settings.getProcessingLease());
    }

    @Bean
    SchedulingConfigurer preferenceIndexingSchedule(
            PreferenceMemoryIndexingWorker worker,
            PreferenceProperties preferences) {
        Duration interval = preferences.getIndexing().getScheduleDelay();
        if (interval == null || interval.isZero() || interval.isNegative()) {
            throw new IllegalStateException("Preference indexing schedule delay must be positive");
        }
        return (ScheduledTaskRegistrar registrar) -> registrar.addFixedDelayTask(worker::poll, interval);
    }
}
