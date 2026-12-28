package com.gabriele.spotifyai.infrastructure.web.controller;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * One guided pass through preference storage, feedback, confirm, and reject.
 *
 * <p>Uses the real controllers, services, and JPA adapters against PostgreSQL.
 * The signed-in user is a test principal. Spotify, Groq, and OpenAI are not called.
 * Docker is required; this test fails when Docker is unavailable.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = false)
@DisplayName("Preference memory walkthrough")
class PreferenceMemoryWalkthroughTest {

    private static final String PREFERENCES = "/api/v1/users/me/preferences";
    private static final String ONBOARDING_TEXT =
            "I enjoy atmospheric music and generally avoid slow ballads.";
    private static final String EXERCISE_TEXT = "I prefer energetic music when exercising.";
    private static final String ACOUSTIC_TEXT = "I like acoustic sets in small rooms.";
    private static final String GENERAL_COMMENT = "The experience was not quite what I wanted.";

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
        registry.add("SPOTIFY_CLIENT_ID", () -> "walkthrough-client");
        registry.add("SPOTIFY_CLIENT_SECRET", () -> "walkthrough-secret");
        registry.add("OPENAI_API_KEY", () -> "walkthrough-not-used");
        registry.add("TOKEN_ENCRYPTION_KEY", () -> "MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI=");
        registry.add("app.preferences.embedding.enabled", () -> "false");
        registry.add("app.preferences.indexing.enabled", () -> "false");
        registry.add("spring.ai.openai.embedding.enabled", () -> "false");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    private UserId userId;
    private RequestPostProcessor login;

    @BeforeEach
    void signedInUser() {
        userId = UserId.generate();
        String spotifyId = "walkthrough-" + userId.value();
        AuthenticatedUser user = new AuthenticatedUser(userId,
                SpotifyProfile.builder().spotifyUserId(spotifyId).displayName("Walkthrough").build());
        login = oauth2Login().oauth2User(ApplicationUserPrincipal.from(user, Map.of("id", spotifyId)));
        jdbc.update("""
                INSERT INTO users (id, spotify_user_id, access_token, token_expires_at)
                VALUES (?, ?, 'walkthrough-not-a-spotify-token', now() + interval '1 hour')
                """, userId.value().value(), spotifyId);
    }

    @Test
    @DisplayName("shouldDemonstrateCompletePreferenceLifecycle")
    void shouldDemonstrateCompletePreferenceLifecycle() throws Exception {
        // STEP 1: SAVE INITIAL PREFERENCES
        String onboardingResponse = mockMvc.perform(put(PREFERENCES + "/profile")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "preferredGenres": ["indie rock", "alternative rock"],
                                  "preferredDecades": [1990, 2000],
                                  "energy": "MEDIUM",
                                  "freeTextPreferences": ["%s"]
                                }
                                """.formatted(ONBOARDING_TEXT)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.<String>read(onboardingResponse, "$.profile.preferredGenres[0]")).isEqualTo("indie rock");
        assertThat(JsonPath.<String>read(onboardingResponse, "$.profile.preferredGenres[1]")).isEqualTo("alternative rock");
        assertThat(JsonPath.<Integer>read(onboardingResponse, "$.profile.preferredDecades[0]")).isEqualTo(1990);
        assertThat(JsonPath.<Integer>read(onboardingResponse, "$.profile.preferredDecades[1]")).isEqualTo(2000);
        assertThat(JsonPath.<String>read(onboardingResponse, "$.profile.energy")).isEqualTo("MEDIUM");
        assertThat(JsonPath.<String>read(onboardingResponse, "$.memories[0].content")).isEqualTo(ONBOARDING_TEXT);
        assertThat(JsonPath.<String>read(onboardingResponse, "$.memories[0].confirmationStatus")).isEqualTo("CONFIRMED");
        assertThat(JsonPath.<Integer>read(onboardingResponse, "$.pendingSuggestionCount")).isZero();

        MemoryRow onboardingRow = memory(ONBOARDING_TEXT);
        assertThat(onboardingRow.confirmationStatus()).isEqualTo("CONFIRMED");
        assertThat(onboardingRow.indexingStatus()).isEqualTo("PENDING");
        assertThat(onboardingRow.confirmedAt()).isNotNull();
        assertThat(onboardingRow.userId()).isEqualTo(userId.value().value());

        // STEP 2: SUBMIT FEEDBACK
        String feedbackResponse = mockMvc.perform(post(PREFERENCES + "/feedback")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "satisfied": false,
                                  "comment": "%s",
                                  "rememberThis": "%s"
                                }
                                """.formatted(GENERAL_COMMENT, EXERCISE_TEXT)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.<Boolean>read(feedbackResponse, "$.feedbackRecorded")).isTrue();
        assertThat(feedbackResponse).doesNotContain(GENERAL_COMMENT);
        String pendingSuggestionId = JsonPath.read(feedbackResponse, "$.suggestion.id");
        assertThat(JsonPath.<String>read(feedbackResponse, "$.suggestion.confirmationStatus")).isEqualTo("PENDING");

        MemoryRow pendingSuggestion = memory(EXERCISE_TEXT);
        assertThat(pendingSuggestion.id().toString()).isEqualTo(pendingSuggestionId);
        assertThat(pendingSuggestion.confirmationStatus()).isEqualTo("PENDING");
        assertThat(pendingSuggestion.indexingStatus()).isEqualTo("NOT_APPLICABLE");
        assertThat(pendingSuggestion.confirmedAt()).isNull();
        assertThat(pendingSuggestion.userId()).isEqualTo(userId.value().value());
        assertThat(rowsContaining(GENERAL_COMMENT)).isZero();

        // STEP 3: RETRIEVE SUGGESTIONS
        String suggestionsResponse = mockMvc.perform(get(PREFERENCES + "/suggestions")
                        .with(onLoopback())
                        .with(login))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.<Integer>read(suggestionsResponse, "$.length()")).isEqualTo(1);
        assertThat(JsonPath.<String>read(suggestionsResponse, "$[0].id")).isEqualTo(pendingSuggestionId);
        assertThat(JsonPath.<String>read(suggestionsResponse, "$[0].content")).isEqualTo(EXERCISE_TEXT);
        assertThat(JsonPath.<String>read(suggestionsResponse, "$[0].confirmationStatus")).isEqualTo("PENDING");

        // STEP 4: CONFIRM SUGGESTION
        String confirmedResponse = mockMvc.perform(post(PREFERENCES + "/suggestions/" + pendingSuggestionId + "/confirm")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(JsonPath.<String>read(confirmedResponse, "$.id")).isEqualTo(pendingSuggestionId);
        assertThat(JsonPath.<String>read(confirmedResponse, "$.confirmationStatus")).isEqualTo("CONFIRMED");
        assertThat(JsonPath.<String>read(confirmedResponse, "$.confirmedAt")).isNotBlank();

        MemoryRow confirmedSuggestion = memory(EXERCISE_TEXT);
        assertThat(confirmedSuggestion.confirmationStatus()).isEqualTo("CONFIRMED");
        assertThat(confirmedSuggestion.indexingStatus()).isEqualTo("PENDING");
        assertThat(confirmedSuggestion.confirmedAt()).isNotNull();

        // STEP 5: REJECT SUGGESTION
        String secondFeedback = mockMvc.perform(post(PREFERENCES + "/feedback")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"satisfied": true, "rememberThis": "%s"}
                                """.formatted(ACOUSTIC_TEXT)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rejectedSuggestionId = JsonPath.read(secondFeedback, "$.suggestion.id");

        mockMvc.perform(post(PREFERENCES + "/suggestions/" + rejectedSuggestionId + "/reject")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login))
                .andExpect(status().isNoContent());

        MemoryRow rejectedSuggestion = memory(ACOUSTIC_TEXT);
        assertThat(rejectedSuggestion.id().toString()).isEqualTo(rejectedSuggestionId);
        assertThat(rejectedSuggestion.confirmationStatus()).isEqualTo("REJECTED");
        assertThat(rejectedSuggestion.indexingStatus()).isEqualTo("NOT_APPLICABLE");
        assertThat(rejectedSuggestion.confirmedAt()).isNull();

        String suggestionsAfterReject = mockMvc.perform(get(PREFERENCES + "/suggestions")
                        .with(onLoopback())
                        .with(login))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<Integer>read(suggestionsAfterReject, "$.length()")).isZero();

        // STEP 6: CHECK DUPLICATES
        String duplicateOnboarding = mockMvc.perform(put(PREFERENCES + "/profile")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "preferredGenres": ["indie rock"],
                                  "energy": "MEDIUM",
                                  "freeTextPreferences": ["%s"]
                                }
                                """.formatted(ONBOARDING_TEXT)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<Integer>read(duplicateOnboarding, "$.memories.length()")).isEqualTo(2);

        String duplicateFeedback = mockMvc.perform(post(PREFERENCES + "/feedback")
                        .with(onLoopback())
                        .with(csrf())
                        .with(login)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"satisfied": true, "rememberThis": "%s"}
                                """.formatted(EXERCISE_TEXT)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        Object duplicateSuggestion = JsonPath.read(duplicateFeedback, "$.suggestion");
        assertThat(duplicateSuggestion).isNull();
        assertThat(liveCopies(ONBOARDING_TEXT)).isEqualTo(1);
        assertThat(liveCopies(EXERCISE_TEXT)).isEqualTo(1);

        // STEP 7: VERIFY DATABASE STATE
        FinalDatabaseState finalDatabaseState = new FinalDatabaseState(
                profileCount(),
                memory(ONBOARDING_TEXT),
                memory(EXERCISE_TEXT),
                memory(ACOUSTIC_TEXT),
                duplicateLiveGroups(),
                rowsContaining(GENERAL_COMMENT),
                embeddingCount());

        assertThat(finalDatabaseState.profiles()).isEqualTo(1);
        assertThat(finalDatabaseState.onboarding().confirmationStatus()).isEqualTo("CONFIRMED");
        assertThat(finalDatabaseState.onboarding().indexingStatus()).isEqualTo("PENDING");
        assertThat(finalDatabaseState.confirmedExercise().confirmationStatus()).isEqualTo("CONFIRMED");
        assertThat(finalDatabaseState.confirmedExercise().indexingStatus()).isEqualTo("PENDING");
        assertThat(finalDatabaseState.rejectedAcoustic().confirmationStatus()).isEqualTo("REJECTED");
        assertThat(finalDatabaseState.rejectedAcoustic().indexingStatus()).isEqualTo("NOT_APPLICABLE");
        assertThat(finalDatabaseState.duplicateLiveGroups()).isZero();
        assertThat(finalDatabaseState.commentRows()).isZero();
        assertThat(finalDatabaseState.embeddingRows()).isZero();
    }

    /**
     * MockMvc calls the app as {@code localhost}. The running app redirects that host to
     * {@code 127.0.0.1} so a Spotify callback stays on one session. These requests already
     * use the address the app expects.
     */
    private static RequestPostProcessor onLoopback() {
        return request -> {
            request.setServerName("127.0.0.1");
            request.setServerPort(8080);
            return request;
        };
    }

    private MemoryRow memory(String content) {
        return jdbc.queryForObject("""
                SELECT id, user_id, content, confirmation_status, indexing_status, confirmed_at
                  FROM preference_memories
                 WHERE user_id = ? AND content = ?
                """, (rs, row) -> new MemoryRow(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("content"),
                rs.getString("confirmation_status"),
                rs.getString("indexing_status"),
                toInstant(rs.getTimestamp("confirmed_at"))), userId.value().value(), content);
    }

    private int liveCopies(String content) {
        Integer copies = jdbc.queryForObject("""
                SELECT count(*)
                  FROM preference_memories
                 WHERE user_id = ?
                   AND lower(content) = lower(?)
                   AND confirmation_status IN ('PENDING', 'CONFIRMED')
                """, Integer.class, userId.value().value(), content);
        return copies == null ? 0 : copies;
    }

    private int duplicateLiveGroups() {
        Integer groups = jdbc.queryForObject("""
                SELECT count(*) FROM (
                    SELECT lower(content)
                      FROM preference_memories
                     WHERE user_id = ?
                       AND confirmation_status IN ('PENDING', 'CONFIRMED')
                     GROUP BY lower(content)
                    HAVING count(*) > 1
                ) duplicates
                """, Integer.class, userId.value().value());
        return groups == null ? 0 : groups;
    }

    private int profileCount() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM user_preference_profiles WHERE user_id = ?",
                Integer.class, userId.value().value());
        return count == null ? 0 : count;
    }

    private int rowsContaining(String text) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memories WHERE content LIKE ?",
                Integer.class, "%" + text + "%");
        return count == null ? 0 : count;
    }

    private int embeddingCount() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memory_embeddings WHERE user_id = ?",
                Integer.class, userId.value().value());
        return count == null ? 0 : count;
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private record MemoryRow(
            UUID id,
            UUID userId,
            String content,
            String confirmationStatus,
            String indexingStatus,
            Instant confirmedAt) {
    }

    private record FinalDatabaseState(
            int profiles,
            MemoryRow onboarding,
            MemoryRow confirmedExercise,
            MemoryRow rejectedAcoustic,
            int duplicateLiveGroups,
            int commentRows,
            int embeddingRows) {
    }
}
