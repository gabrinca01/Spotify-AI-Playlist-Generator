package com.gabriele.spotifyai.infrastructure.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Preference embedding and indexing settings. Disabled unless
 * {@code PREFERENCE_INDEXING_ENABLED} is true, so a missing OpenAI key does not
 * affect Groq chat.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.preferences")
public class PreferenceProperties {

    private Embedding embedding = new Embedding();
    private Indexing indexing = new Indexing();

    @Getter
    @Setter
    public static class Embedding {
        private boolean enabled = false;
        private String model = "text-embedding-3-small";
        private int dimensions = 1536;
    }

    @Getter
    @Setter
    public static class Indexing {
        private boolean enabled = false;
        private Duration scheduleDelay = Duration.ofSeconds(30);
        private int maxAttempts = 5;
        private int batchSize = 10;
        private Duration processingLease = Duration.ofMinutes(2);
        private Duration retryBackoff = Duration.ofMinutes(1);
    }
}
