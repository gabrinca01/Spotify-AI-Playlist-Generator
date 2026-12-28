package com.gabriele.spotifyai.infrastructure.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Turns the embedding client on when indexing or retrieval needs it.
 *
 * <p>The source is inserted under system properties and test overrides, and above
 * {@code application.yml}, so an explicit test value still wins. The indexing
 * worker flag is left untouched.
 */
public class PreferenceEmbeddingClientEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String SOURCE_NAME = "preferenceEmbeddingClient";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        boolean indexing = featureEnabled(
                environment, "app.preferences.indexing.enabled", "PREFERENCE_INDEXING_ENABLED");
        boolean retrieval = featureEnabled(
                environment, "app.preferences.retrieval.enabled", "PREFERENCE_RETRIEVAL_ENABLED");
        if (!indexing && !retrieval) {
            return;
        }
        String provider = resolved(
                environment, "app.preferences.embedding.provider", "PREFERENCE_EMBEDDING_PROVIDER", "openai");
        Map<String, Object> forced = new LinkedHashMap<>();
        forced.put("app.preferences.embedding.enabled", "true");
        if (!"ollama".equalsIgnoreCase(provider)) {
            forced.put("spring.ai.openai.embedding.enabled", "true");
        }
        MapPropertySource activation = new MapPropertySource(SOURCE_NAME, forced);
        String anchor = applicationConfigAnchor(environment);
        if (anchor == null) {
            // Stay below OS/env/system overrides and above Boot config data.
            if (environment.getPropertySources().contains("systemEnvironment")) {
                environment.getPropertySources().addAfter("systemEnvironment", activation);
            } else {
                environment.getPropertySources().addLast(activation);
            }
        } else {
            environment.getPropertySources().addBefore(anchor, activation);
        }
    }

    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }

    /**
     * Boot 2 named config sources {@code applicationConfig: ...}. Boot 3 names them
     * {@code Config resource 'class path resource [application.yml]' ...}. Either
     * must sit below the forced embedding activation.
     */
    static boolean featureEnabled(ConfigurableEnvironment environment, String property, String envName) {
        if (Boolean.parseBoolean(environment.getProperty(envName, "false"))) {
            return true;
        }
        String value = environment.getProperty(property);
        return value != null && !value.contains("${") && Boolean.parseBoolean(value);
    }

    static String resolved(ConfigurableEnvironment environment, String property, String envName, String fallback) {
        String value = environment.getProperty(property);
        if (value != null && !value.isBlank() && !value.contains("${")) {
            return value;
        }
        String envValue = environment.getProperty(envName);
        if (envValue != null && !envValue.isBlank()) {
            return envValue;
        }
        return fallback;
    }

    static String applicationConfigAnchor(ConfigurableEnvironment environment) {
        String boot3 = null;
        for (PropertySource<?> source : environment.getPropertySources()) {
            String name = source.getName();
            if (name.startsWith("applicationConfig:")) {
                return name;
            }
            if (boot3 == null && (name.contains("application.yml")
                    || name.contains("application.yaml")
                    || name.contains("application.properties"))) {
                boot3 = name;
            }
        }
        return boot3;
    }
}
