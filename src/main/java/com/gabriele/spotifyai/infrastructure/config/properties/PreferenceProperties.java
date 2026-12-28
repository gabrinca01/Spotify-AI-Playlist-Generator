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
        /** {@code openai} or {@code ollama}. Chat stays on Groq either way. */
        private String provider = "openai";
        private String model = "text-embedding-3-small";
        private int dimensions = 1536;
        /** Used when {@code provider} is {@code ollama}. */
        private String baseUrl = "http://localhost:11434";
        private Duration timeout = Duration.ofSeconds(30);
        /** Bounded retries for transient provider failures. */
        private int maxAttempts = 2;
    }

    @Getter
    @Setter
    public static class Indexing {
        private boolean enabled = false;
        /** Background poll. Stays off unless this is set as well as {@link #enabled}. */
        private boolean workerEnabled = false;
        private Duration scheduleDelay = Duration.ofSeconds(30);
        private int maxAttempts = 3;
        private int batchSize = 10;
        /** A PROCESSING row older than this is treated as abandoned. */
        private Duration processingLease = Duration.ofMinutes(2);
        private Duration initialRetryDelay = Duration.ofSeconds(30);
        private Duration maxRetryDelay = Duration.ofMinutes(10);
    }
}
