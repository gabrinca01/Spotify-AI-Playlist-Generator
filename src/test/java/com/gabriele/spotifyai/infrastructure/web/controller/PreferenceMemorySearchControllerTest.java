package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.service.PreferenceMemoryIndexingWorker;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.InMemoryPreferenceMemorySearchAdapter;
import com.gabriele.spotifyai.infrastructure.security.ApplicationUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP search with retrieval on and the indexing worker off. The test profile
 * uses the deterministic embedding adapter, so OpenAI is not called.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "oauth"})
@TestPropertySource(properties = {
        "app.preferences.retrieval.enabled=true",
        "app.preferences.indexing.enabled=false",
        "app.preferences.indexing.worker-enabled=false",
        "app.preferences.embedding.enabled=false"
})
@DisplayName("Preference memory search API")
class PreferenceMemorySearchControllerTest {

    private static final String SEARCH = "/api/v1/users/me/preferences/memories/search";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private InMemoryPreferenceMemorySearchAdapter searches;

    @Autowired(required = false)
    private PreferenceMemoryIndexingWorker worker;

    @BeforeEach
    void resetSearch() {
        searches.clear();
    }

    @Test
    @DisplayName("shouldReturnTheAuthenticatedUsersMatches")
    void shouldReturnTheAuthenticatedUsersMatches() throws Exception {
        assertThat(worker).isNull();
        TestUser alice = newUser();
        TestUser bob = newUser();
        PreferenceMemoryId memoryId = PreferenceMemoryId.generate();
        searches.seed(alice.userId(), List.of(new PreferenceMemoryMatch(
                memoryId, "I prefer energetic music when exercising.", PreferenceOrigin.EXPLICIT_FEEDBACK, 0.12d)));

        mockMvc.perform(post(SEARCH).with(csrf()).with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"I enjoy energetic music when exercising\",\"limit\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(1))
                .andExpect(jsonPath("$.results[0].memoryId").value(memoryId.value().toString()))
                .andExpect(jsonPath("$.results[0].content").value("I prefer energetic music when exercising."))
                .andExpect(jsonPath("$.results[0].origin").value("EXPLICIT_FEEDBACK"))
                .andExpect(jsonPath("$.results[0].cosineDistance").value(0.12))
                .andExpect(jsonPath("$.results[0].userId").doesNotExist());
        mockMvc.perform(post(SEARCH).with(csrf()).with(bob.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"I enjoy energetic music when exercising\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(0));

        assertThat(searches.calls()).hasSize(2);
        assertThat(searches.calls().get(0).owner()).isEqualTo(alice.userId());
        assertThat(searches.calls().get(0).model()).isEqualTo("text-embedding-3-small");
        assertThat(searches.calls().get(0).limit()).isEqualTo(5);
        assertThat(searches.calls().get(1).owner()).isEqualTo(bob.userId());
        assertThat(searches.calls().get(1).limit()).isEqualTo(5);
    }

    @Test
    @DisplayName("shouldRejectInvalidQueriesAndLimits")
    void shouldRejectInvalidQueriesAndLimits() throws Exception {
        TestUser alice = newUser();

        mockMvc.perform(post(SEARCH).with(csrf()).with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(SEARCH).with(csrf()).with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"" + "a".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(SEARCH).with(csrf()).with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"energetic\",\"limit\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(SEARCH).with(csrf()).with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"energetic\",\"limit\":11}"))
                .andExpect(status().isBadRequest());
        assertThat(searches.calls()).isEmpty();
    }

    private static TestUser newUser() {
        UserId userId = UserId.generate();
        String spotifyId = "search-" + userId.value();
        AuthenticatedUser user = new AuthenticatedUser(userId,
                SpotifyProfile.builder().spotifyUserId(spotifyId).displayName("Search").build());
        return new TestUser(userId, oauth2Login().oauth2User(ApplicationUserPrincipal.from(user, Map.of("id", spotifyId))));
    }

    private record TestUser(UserId userId, RequestPostProcessor login) {
    }
}
