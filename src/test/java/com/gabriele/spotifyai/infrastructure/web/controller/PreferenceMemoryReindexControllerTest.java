package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.security.ApplicationUserPrincipal;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP reindex while the worker flag is on. The test profile supplies the in-memory
 * repository and does not start the OpenAI client.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "oauth"})
@TestPropertySource(properties = {
        "app.preferences.indexing.enabled=true",
        "app.preferences.indexing.worker-enabled=true",
        "app.preferences.embedding.enabled=false"
})
@DisplayName("Preference memory reindex API")
class PreferenceMemoryReindexControllerTest {

    private static final String PREFERENCES = "/api/v1/users/me/preferences";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("shouldAcceptReindexOfAPendingConfirmedMemory")
    void shouldAcceptReindexOfAPendingConfirmedMemory() throws Exception {
        TestUser alice = newUser();
        String memoryId = save(alice, "I enjoy atmospheric music.");

        mockMvc.perform(post(PREFERENCES + "/memories/" + memoryId + "/reindex").with(csrf()).with(alice.login()))
                .andExpect(status().isAccepted());
        mockMvc.perform(post(PREFERENCES + "/memories/" + memoryId + "/reindex").with(csrf()).with(alice.login()))
                .andExpect(status().isAccepted());
    }

    @Test
    @DisplayName("shouldHideAnotherUsersMemoryAndRejectAnUnconfirmedSuggestion")
    void shouldHideAnotherUsersMemoryAndRejectAnUnconfirmedSuggestion() throws Exception {
        TestUser alice = newUser();
        TestUser bob = newUser();
        String memoryId = save(alice, "Alice likes jazz.");
        String suggestionId = suggestion(alice);

        mockMvc.perform(post(PREFERENCES + "/memories/" + memoryId + "/reindex").with(csrf()).with(bob.login()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(PREFERENCES + "/memories/" + UUID.randomUUID() + "/reindex").with(csrf()).with(alice.login()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(PREFERENCES + "/memories/" + suggestionId + "/reindex").with(csrf()).with(alice.login()))
                .andExpect(status().isConflict());
        mockMvc.perform(post(PREFERENCES + "/suggestions/" + suggestionId + "/reject").with(csrf()).with(alice.login()))
                .andExpect(status().isNoContent());
        mockMvc.perform(post(PREFERENCES + "/memories/" + suggestionId + "/reindex").with(csrf()).with(alice.login()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("jazz"))));
    }

    private String save(TestUser user, String text) throws Exception {
        String body = mockMvc.perform(put(PREFERENCES + "/profile").with(csrf()).with(user.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"preferredGenres": ["jazz"], "freeTextPreferences": ["%s"]}
                                """.formatted(text)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.memories[0].id");
    }

    private String suggestion(TestUser user) throws Exception {
        String body = mockMvc.perform(post(PREFERENCES + "/feedback").with(csrf()).with(user.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"satisfied": true, "rememberThis": "I prefer energetic music."}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.suggestion.id");
    }

    private static TestUser newUser() {
        UserId userId = UserId.generate();
        String spotifyId = "reindex-" + userId.value();
        AuthenticatedUser user = new AuthenticatedUser(userId,
                SpotifyProfile.builder().spotifyUserId(spotifyId).displayName("Reindex").build());
        return new TestUser(oauth2Login().oauth2User(ApplicationUserPrincipal.from(user, Map.of("id", spotifyId))));
    }

    private record TestUser(RequestPostProcessor login) {
    }
}
