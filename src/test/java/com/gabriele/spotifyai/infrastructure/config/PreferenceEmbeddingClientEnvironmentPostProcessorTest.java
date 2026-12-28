package com.gabriele.spotifyai.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.mock.env.MockPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Preference embedding client activation")
class PreferenceEmbeddingClientEnvironmentPostProcessorTest {

    private final PreferenceEmbeddingClientEnvironmentPostProcessor processor =
            new PreferenceEmbeddingClientEnvironmentPostProcessor();

    @Test
    @DisplayName("shouldRegisterTheProcessorInSpringFactories")
    void shouldRegisterTheProcessorInSpringFactories() {
        assertThat(SpringFactoriesLoader.loadFactoryNames(
                EnvironmentPostProcessor.class, getClass().getClassLoader()))
                .contains(PreferenceEmbeddingClientEnvironmentPostProcessor.class.getName());
    }

    @Test
    @DisplayName("shouldEnableTheEmbeddingClientForRetrievalWithoutEnablingTheWorker")
    void shouldEnableTheEmbeddingClientForRetrievalWithoutEnablingTheWorker() {
        StandardEnvironment environment = environment(Map.of("PREFERENCE_RETRIEVAL_ENABLED", "true"));

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("app.preferences.retrieval.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("app.preferences.indexing.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("app.preferences.indexing.worker-enabled")).isEqualTo("false");
        assertThat(environment.getProperty("app.preferences.embedding.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("spring.ai.openai.embedding.enabled")).isEqualTo("true");
    }

    @Test
    @DisplayName("shouldLeaveTheOpenAiClientOffWhenOllamaIsSelected")
    void shouldLeaveTheOpenAiClientOffWhenOllamaIsSelected() {
        StandardEnvironment environment = environment(Map.of("PREFERENCE_RETRIEVAL_ENABLED", "true"));
        environment.getPropertySources().addFirst(new MockPropertySource("provider")
                .withProperty("app.preferences.embedding.provider", "ollama"));

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("app.preferences.embedding.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("spring.ai.openai.embedding.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("app.preferences.indexing.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("app.preferences.indexing.worker-enabled")).isEqualTo("false");
    }

    @Test
    @DisplayName("shouldEnableEmbeddingWhenBoot3NamesTheApplicationConfigSource")
    void shouldEnableEmbeddingWhenBoot3NamesTheApplicationConfigSource() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MockPropertySource("test-overrides")
                .withProperty("PREFERENCE_RETRIEVAL_ENABLED", "true")
                .withProperty("PREFERENCE_EMBEDDING_PROVIDER", "ollama"));
        environment.getPropertySources().addLast(new MapPropertySource(
                "Config resource 'class path resource [application.yml]' via location 'optional:classpath:/'",
                Map.of(
                        "app.preferences.retrieval.enabled", "${PREFERENCE_RETRIEVAL_ENABLED:false}",
                        "app.preferences.indexing.enabled", "${PREFERENCE_INDEXING_ENABLED:false}",
                        "app.preferences.embedding.enabled", "${PREFERENCE_INDEXING_ENABLED:false}",
                        "app.preferences.embedding.provider", "${PREFERENCE_EMBEDDING_PROVIDER:openai}",
                        "spring.ai.openai.embedding.enabled", "${PREFERENCE_INDEXING_ENABLED:false}")));

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("app.preferences.embedding.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("spring.ai.openai.embedding.enabled")).isEqualTo("false");
    }

    @Test
    @DisplayName("shouldEnableEmbeddingFromTheRetrievalEnvVarBeforeYamlIsBound")
    void shouldEnableEmbeddingFromTheRetrievalEnvVarBeforeYamlIsBound() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MockPropertySource("early-env")
                .withProperty("PREFERENCE_RETRIEVAL_ENABLED", "true")
                .withProperty("PREFERENCE_EMBEDDING_PROVIDER", "ollama"));

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getPropertySources().contains(
                PreferenceEmbeddingClientEnvironmentPostProcessor.SOURCE_NAME)).isTrue();
        assertThat(environment.getProperty("app.preferences.embedding.enabled")).isEqualTo("true");
        assertThat(environment.getProperty("spring.ai.openai.embedding.enabled")).isNotEqualTo("true");
    }

    @Test
    @DisplayName("shouldLeaveTheEmbeddingClientOffWhenBothFeaturesAreDisabled")
    void shouldLeaveTheEmbeddingClientOffWhenBothFeaturesAreDisabled() {
        StandardEnvironment environment = environment(Map.of());

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getPropertySources().contains(
                PreferenceEmbeddingClientEnvironmentPostProcessor.SOURCE_NAME)).isFalse();
        assertThat(environment.getProperty("app.preferences.embedding.enabled")).isEqualTo("false");
        assertThat(environment.getProperty("spring.ai.openai.embedding.enabled")).isEqualTo("false");
    }

    private static StandardEnvironment environment(Map<String, String> overrides) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MockPropertySource("test-overrides")
                .withProperty("PREFERENCE_RETRIEVAL_ENABLED",
                        overrides.getOrDefault("PREFERENCE_RETRIEVAL_ENABLED", "false"))
                .withProperty("PREFERENCE_EMBEDDING_PROVIDER",
                        overrides.getOrDefault("PREFERENCE_EMBEDDING_PROVIDER", "openai"))
                .withProperty("PREFERENCE_INDEXING_ENABLED",
                        overrides.getOrDefault("PREFERENCE_INDEXING_ENABLED", "false")));
        environment.getPropertySources().addLast(new MapPropertySource(
                "applicationConfig: [classpath:/application.yml]",
                Map.of(
                        "app.preferences.retrieval.enabled", "${PREFERENCE_RETRIEVAL_ENABLED:false}",
                        "app.preferences.indexing.enabled", "${PREFERENCE_INDEXING_ENABLED:false}",
                        "app.preferences.indexing.worker-enabled", "${PREFERENCE_INDEXING_WORKER_ENABLED:false}",
                        "app.preferences.embedding.enabled", "${PREFERENCE_INDEXING_ENABLED:false}",
                        "spring.ai.openai.embedding.enabled", "${PREFERENCE_INDEXING_ENABLED:false}")));
        return environment;
    }
}
