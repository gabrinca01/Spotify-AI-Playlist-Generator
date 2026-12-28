package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.service.PreferenceMemoryIndexingWorker;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.security.ApplicationUserPrincipal;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Manual reindex through the REST endpoint, then one real worker poll.
 * The embedding port is a deterministic fake. OpenAI is not called.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PreferenceMemoryReindexWorkerIntegrationTest.DeterministicEmbeddings.class)
@Testcontainers(disabledWithoutDocker = false)
@DisplayName("Preference memory reindex worker")
class PreferenceMemoryReindexWorkerIntegrationTest {

    private static final String PREFERENCES = "/api/v1/users/me/preferences";
    private static final String TEXT = "I enjoy atmospheric music.";

    static final AtomicInteger EMBEDDING_CALLS = new AtomicInteger();

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("pgvector/pgvector:0.8.7-pg16-bookworm")
            .withDatabaseName("spotify_ai_test")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("SPOTIFY_CLIENT_ID", () -> "reindex-client");
        registry.add("SPOTIFY_CLIENT_SECRET", () -> "reindex-secret");
        registry.add("OPENAI_API_KEY", () -> "reindex-chat-key-not-used");
        registry.add("OPENAI_EMBEDDING_API_KEY", () -> "reindex-embedding-key-not-used");
        registry.add("TOKEN_ENCRYPTION_KEY", () -> "MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI=");
        registry.add("app.preferences.embedding.enabled", () -> "false");
        registry.add("app.preferences.embedding.provider", () -> "openai");
        registry.add("app.preferences.embedding.model", () -> "text-embedding-3-small");
        registry.add("app.preferences.embedding.dimensions", () -> "1536");
        registry.add("app.preferences.indexing.enabled", () -> "true");
        registry.add("app.preferences.indexing.worker-enabled", () -> "true");
        registry.add("app.preferences.indexing.schedule-delay", () -> "1h");
        registry.add("app.preferences.retrieval.strategy", () -> "embedding-only-v1");
        registry.add("app.preferences.rerank.enabled", () -> "false");
        registry.add("spring.ai.openai.embedding.enabled", () -> "false");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PreferenceMemoryIndexingWorker worker;

    private UserId userId;
    private RequestPostProcessor login;

    @BeforeEach
    void signedInUser() {
        userId = UserId.generate();
        String spotifyId = "reindex-worker-" + userId.value();
        AuthenticatedUser user = new AuthenticatedUser(userId,
                SpotifyProfile.builder().spotifyUserId(spotifyId).displayName("Reindex").build());
        login = oauth2Login().oauth2User(ApplicationUserPrincipal.from(user, Map.of("id", spotifyId)));
        jdbc.update("""
                INSERT INTO users (id, spotify_user_id, access_token, token_expires_at)
                VALUES (?, ?, 'reindex-not-a-spotify-token', now() + interval '1 hour')
                """, userId.value().value(), spotifyId);
    }

    @Test
    @DisplayName("shouldIndexAManuallyRequeuedMemoryOnTheNextPoll")
    void shouldIndexAManuallyRequeuedMemoryOnTheNextPoll() throws Exception {
        worker.poll();
        int callsBefore = EMBEDDING_CALLS.get();

        String memoryId = saveConfirmedMemory();
        worker.poll();

        assertThat(statusOf(memoryId)).isEqualTo("INDEXED");
        assertThat(attemptsOf(memoryId)).isEqualTo(1);
        assertThat(confirmationOf(memoryId)).isEqualTo("CONFIRMED");
        assertThat(EMBEDDING_CALLS.get()).isEqualTo(callsBefore + 1);
        String firstVector = vectorOf(memoryId);

        mockMvc.perform(post(PREFERENCES + "/memories/" + memoryId + "/reindex")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login))
                .andExpect(status().isAccepted());

        assertThat(statusOf(memoryId)).isEqualTo("PENDING");
        assertThat(attemptsOf(memoryId)).isZero();
        assertThat(confirmationOf(memoryId)).isEqualTo("CONFIRMED");
        assertThat(EMBEDDING_CALLS.get()).isEqualTo(callsBefore + 1);
        assertThat(vectorOf(memoryId)).isEqualTo(firstVector);

        worker.poll();

        assertThat(statusOf(memoryId)).isEqualTo("INDEXED");
        assertThat(attemptsOf(memoryId)).isEqualTo(1);
        assertThat(confirmationOf(memoryId)).isEqualTo("CONFIRMED");
        assertThat(embeddingRows(memoryId)).isEqualTo(1);
        assertThat(EMBEDDING_CALLS.get()).isEqualTo(callsBefore + 2);
        assertThat(vectorOf(memoryId)).isNotEqualTo(firstVector);
        assertThat(vectorOf(memoryId)).startsWith("[" + (callsBefore + 2) + ",");
    }

    private String saveConfirmedMemory() throws Exception {
        String body = mockMvc.perform(put(PREFERENCES + "/profile")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"preferredGenres": ["jazz"], "freeTextPreferences": ["%s"]}
                                """.formatted(TEXT)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.memories[0].id");
    }

    private String statusOf(String memoryId) {
        return column(memoryId, "indexing_status");
    }

    private String confirmationOf(String memoryId) {
        return column(memoryId, "confirmation_status");
    }

    private int attemptsOf(String memoryId) {
        Integer attempts = jdbc.queryForObject(
                "SELECT indexing_attempts FROM preference_memories WHERE id = ?",
                Integer.class, UUID.fromString(memoryId));
        return attempts == null ? 0 : attempts;
    }

    private String column(String memoryId, String column) {
        return jdbc.queryForObject(
                "SELECT " + column + " FROM preference_memories WHERE id = ? AND user_id = ?",
                String.class, UUID.fromString(memoryId), userId.value().value());
    }

    private String vectorOf(String memoryId) {
        return jdbc.queryForObject(
                "SELECT embedding::text FROM preference_memory_embeddings WHERE memory_id = ? AND user_id = ?",
                String.class, UUID.fromString(memoryId), userId.value().value());
    }

    private int embeddingRows(String memoryId) {
        Integer rows = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memory_embeddings WHERE memory_id = ?",
                Integer.class, UUID.fromString(memoryId));
        return rows == null ? 0 : rows;
    }

    private static RequestPostProcessor onLoopback() {
        return request -> {
            request.setServerName("127.0.0.1");
            request.setServerPort(8080);
            return request;
        };
    }

    @TestConfiguration
    static class DeterministicEmbeddings {

        @Bean
        @Primary
        PreferenceEmbeddingPort preferenceEmbeddingPort() {
            return text -> {
                int call = EMBEDDING_CALLS.incrementAndGet();
                float[] values = new float[1536];
                values[0] = call;
                return EmbeddingVector.of("text-embedding-3-small", values, 1536);
            };
        }
    }
}
