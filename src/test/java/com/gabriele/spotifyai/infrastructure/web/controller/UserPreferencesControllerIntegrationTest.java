package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.security.ApplicationUserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end HTTP tests for preference ownership. Uses the real security filter chain,
 * the real {@code CurrentUserPort} adapter and the in-memory repositories of the
 * {@code test} profile. Every test uses fresh users because the repositories are shared
 * by the Spring context.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "oauth"})
@DisplayName("UserPreferencesController Integration")
class UserPreferencesControllerIntegrationTest {

    private static final String PREFERENCES = "/api/v1/users/me/preferences";
    private static final String PROFILE = PREFERENCES + "/profile";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("shouldRejectUnauthenticatedRequests")
    void shouldRejectUnauthenticatedRequests() throws Exception {
        mockMvc.perform(get(PREFERENCES)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(PROFILE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(PREFERENCES).with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(post(PREFERENCES + "/memories/" + java.util.UUID.randomUUID() + "/reindex").with(csrf()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(PREFERENCES + "/memories/search").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"energetic music\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("shouldRefuseSearchWhenRetrievalIsDisabled")
    void shouldRefuseSearchWhenRetrievalIsDisabled() throws Exception {
        var alice = newUser();

        mockMvc.perform(post(PREFERENCES + "/memories/search")
                        .with(csrf())
                        .with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"energetic music\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("RETRIEVAL_UNAVAILABLE"));
        mockMvc.perform(post(PREFERENCES + "/memories/search")
                        .with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"energetic music\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("shouldRefuseReindexWhenTheWorkerIsDisabled")
    void shouldRefuseReindexWhenTheWorkerIsDisabled() throws Exception {
        var alice = newUser();

        mockMvc.perform(post(PREFERENCES + "/memories/" + java.util.UUID.randomUUID() + "/reindex")
                        .with(csrf())
                        .with(alice.login()))
                .andExpect(status().isNotFound());
        String saved = mockMvc.perform(put(PREFERENCES + "/profile")
                        .with(csrf())
                        .with(alice.login())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"preferredGenres": ["jazz"], "freeTextPreferences": ["I enjoy atmospheric music."]}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String memoryId = com.jayway.jsonpath.JsonPath.read(saved, "$.memories[0].id");
        mockMvc.perform(post(PREFERENCES + "/memories/" + memoryId + "/reindex")
                        .with(csrf())
                        .with(alice.login()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("INDEXING_UNAVAILABLE"));
        mockMvc.perform(post(PREFERENCES + "/memories/" + java.util.UUID.randomUUID() + "/reindex")
                        .with(alice.login()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("shouldStoreOnboardingTextAsConfirmed")
    void shouldStoreOnboardingTextAsConfirmed() throws Exception {
        var alice = newUser();

        mockMvc.perform(put(PROFILE).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "preferredGenres": ["Alternative Rock", "indie rock"],
                          "preferredDecades": [1990, 2000],
                          "preferredMoods": ["atmospheric"],
                          "energy": "MEDIUM",
                          "freeTextPreferences": ["I enjoy atmospheric music and generally avoid slow ballads."]
                        }
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.preferredGenres[0]").value("alternative rock"))
                .andExpect(jsonPath("$.profile.energy").value("MEDIUM"))
                .andExpect(jsonPath("$.memories", hasSize(1)))
                .andExpect(jsonPath("$.memories[0].origin").value("ONBOARDING"))
                .andExpect(jsonPath("$.memories[0].confirmationStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.memories[0].indexingStatus").value("PENDING"))
                .andExpect(jsonPath("$.memories[0].updatedAt").exists())
                .andExpect(jsonPath("$.pendingSuggestionCount").value(0));
    }

    @Test
    @DisplayName("shouldNotExposeOneUsersPreferencesToAnother")
    void shouldNotExposeOneUsersPreferencesToAnother() throws Exception {
        var alice = newUser();
        var bob = newUser();
        savePreferences(alice, "jazz", "Alice's private preference.");

        mockMvc.perform(get(PREFERENCES).with(bob.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile").doesNotExist())
                .andExpect(jsonPath("$.memories", hasSize(0)));
    }

    @Test
    @DisplayName("shouldIgnoreUserIdSuppliedInRequestBody")
    void shouldIgnoreUserIdSuppliedInRequestBody() throws Exception {
        var alice = newUser();
        var bob = newUser();

        mockMvc.perform(put(PROFILE).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"userId": "%s", "preferredGenres": ["jazz"], "freeTextPreferences": ["Written by Alice."]}
                        """.formatted(bob.userId().value())))
                .andExpect(status().isOk());

        mockMvc.perform(get(PREFERENCES).with(bob.login()))
                .andExpect(jsonPath("$.profile").doesNotExist())
                .andExpect(jsonPath("$.memories", hasSize(0)));
        mockMvc.perform(get(PREFERENCES).with(alice.login()))
                .andExpect(jsonPath("$.profile.preferredGenres[0]").value("jazz"))
                .andExpect(jsonPath("$.memories[0].content").value("Written by Alice."));
    }

    @Test
    @DisplayName("shouldReplaceProfileOnRepeatedUpdates")
    void shouldReplaceProfileOnRepeatedUpdates() throws Exception {
        var alice = newUser();
        savePreferences(alice, "jazz", null);
        savePreferences(alice, "blues", null);

        mockMvc.perform(get(PREFERENCES).with(alice.login()))
                .andExpect(jsonPath("$.profile.preferredGenres", hasSize(1)))
                .andExpect(jsonPath("$.profile.preferredGenres[0]").value("blues"));
    }

    @Test
    @DisplayName("shouldDeleteOnlyAuthenticatedUsersPreferences")
    void shouldDeleteOnlyAuthenticatedUsersPreferences() throws Exception {
        var alice = newUser();
        var bob = newUser();
        savePreferences(alice, "jazz", "Alice text.");
        savePreferences(bob, "rock", "Bob text.");

        mockMvc.perform(delete(PREFERENCES).with(csrf()).with(alice.login())).andExpect(status().isNoContent());

        mockMvc.perform(get(PREFERENCES).with(alice.login()))
                .andExpect(jsonPath("$.profile").doesNotExist())
                .andExpect(jsonPath("$.memories", hasSize(0)));
        mockMvc.perform(get(PREFERENCES).with(bob.login()))
                .andExpect(jsonPath("$.profile.preferredGenres[0]").value("rock"))
                .andExpect(jsonPath("$.memories", hasSize(1)));
    }

    @Test
    @DisplayName("shouldRejectInvalidPreferencesWith400")
    void shouldRejectInvalidPreferencesWith400() throws Exception {
        var alice = newUser();

        mockMvc.perform(put(PROFILE).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energy\": \"EXTREME\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MALFORMED_REQUEST"));
        mockMvc.perform(put(PROFILE).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preferredDecades\": [1995]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
        mockMvc.perform(put(PROFILE).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"freeTextPreferences\": [\"   \"]}"))
                .andExpect(status().isBadRequest());
    }

    private void savePreferences(TestUser user, String genre, String freeText) throws Exception {
        String freeTextJson = freeText == null ? "[]" : "[\"" + freeText + "\"]";
        mockMvc.perform(put(PROFILE).with(csrf()).with(user.login()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"preferredGenres": ["%s"], "freeTextPreferences": %s}
                        """.formatted(genre, freeTextJson)))
                .andExpect(status().isOk());
    }

    private static TestUser newUser() {
        UserId userId = UserId.generate();
        String spotifyId = "spotify-" + userId.value();
        AuthenticatedUser user = new AuthenticatedUser(userId,
                SpotifyProfile.builder().spotifyUserId(spotifyId).displayName("Test").build());
        return new TestUser(userId, ApplicationUserPrincipal.from(user, Map.of("id", spotifyId)));
    }

    private record TestUser(UserId userId, ApplicationUserPrincipal principal) {
        RequestPostProcessor login() {
            return oauth2Login().oauth2User(principal);
        }
    }
}
