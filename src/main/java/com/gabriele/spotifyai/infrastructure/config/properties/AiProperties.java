package com.gabriele.spotifyai.infrastructure.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Type-safe configuration for AI integration settings.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.ai")
public class AiProperties {

    /** Prompt template version for traceability and A/B testing. */
    private String promptVersion = "v1";

    /** Maximum tokens for AI completion requests. */
    private int maxTokens = 2048;
}
