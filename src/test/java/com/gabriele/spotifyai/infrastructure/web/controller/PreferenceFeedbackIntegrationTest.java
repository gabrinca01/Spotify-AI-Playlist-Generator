package com.gabriele.spotifyai.infrastructure.web.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.security.ApplicationUserPrincipal;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP tests for feedback and suggestion decisions. Uses the real security chain,
 * including CSRF, and the in-memory repositories of the {@code test} profile.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "oauth"})
@DisplayName("Preference feedback integration")
class PreferenceFeedbackIntegrationTest {

    private static final String PREFERENCES = "/api/v1/users/me/preferences";
    private static final String FEEDBACK = PREFERENCES + "/feedback";
    private static final String SUGGESTIONS = PREFERENCES + "/suggestions";
    private static final String COMMENT = "COMMENT-SENTINEL-9f3a too many slow songs";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("shouldRejectUnauthenticatedFeedback")
    void shouldRejectUnauthenticatedFeedback() throws Exception {
        mockMvc.perform(post(FEEDBACK).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"satisfied\": true}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("shouldRejectFeedbackWithoutOrWithInvalidCsrf")
    void shouldRejectFeedbackWithoutOrWithInvalidCsrf() throws Exception {
        var alice = newUser();
        String body = "{\"satisfied\": true}";

        mockMvc.perform(post(FEEDBACK).with(alice.login()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(FEEDBACK).with(alice.login()).with(csrf().asHeader().useInvalidToken())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(SUGGESTIONS).with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("shouldRecordFeedbackAndDiscardTheComment")
    void shouldRecordFeedbackAndDiscardTheComment() throws Exception {
        var alice = newUser();
        Logger logger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        MvcResult result;
        try {
            result = mockMvc.perform(post(FEEDBACK).with(csrf()).with(alice.login())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"satisfied": false, "comment": "%s"}
                                    """.formatted(COMMENT)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.feedbackRecorded").value(true))
                    .andExpect(jsonPath("$.suggestion").value(nullValue()))
                    .andExpect(jsonPath("$.comment").doesNotExist())
                    .andExpect(content().string(not(containsString("SENTINEL"))))
                    .andReturn();
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(result.getResponse().getContentAsString()).doesNotContain("SENTINEL");
        assertThat(appender.list).allSatisfy(event ->
                assertThat(event.getFormattedMessage()).doesNotContain("SENTINEL"));
        mockMvc.perform(get(PREFERENCES).with(alice.login()))
                .andExpect(jsonPath("$.memories", hasSize(0)));
        mockMvc.perform(get(SUGGESTIONS).with(alice.login()))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("shouldCreateReviewAndConfirmASuggestionWithCsrf")
    void shouldCreateReviewAndConfirmASuggestionWithCsrf() throws Exception {
        var alice = newUser();
        saveOnboarding(alice, "I enjoy atmospheric music.");

        String suggestionId = suggestionId(mockMvc.perform(post(FEEDBACK).with(csrf()).with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"satisfied": false, "comment": "%s",
                                 "rememberThis": "I prefer energetic music when exercising."}
                                """.formatted(COMMENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feedbackRecorded").value(true))
                .andExpect(jsonPath("$.suggestion.confirmationStatus").value("PENDING"))
                .andExpect(jsonPath("$.comment").doesNotExist())
                .andExpect(content().string(not(containsString("SENTINEL"))))
                .andReturn());

        mockMvc.perform(get(SUGGESTIONS).with(alice.login()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(suggestionId))
                .andExpect(jsonPath("$[0].content").value("I prefer energetic music when exercising."))
                .andExpect(jsonPath("$[0].confirmationStatus").value("PENDING"));

        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/confirm").with(alice.login()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/confirm")
                        .with(alice.login()).with(csrf().asHeader().useInvalidToken()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/confirm").with(csrf()).with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmationStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedAt").isNotEmpty())
                .andExpect(jsonPath("$.origin").value("EXPLICIT_FEEDBACK"));
        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/confirm").with(csrf()).with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmationStatus").value("CONFIRMED"));

        mockMvc.perform(get(SUGGESTIONS).with(alice.login())).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get(PREFERENCES).with(alice.login()))
                .andExpect(jsonPath("$.memories", hasSize(2)))
                .andExpect(jsonPath("$.memories[0].origin").value("ONBOARDING"))
                .andExpect(jsonPath("$.memories[0].confirmationStatus").value("CONFIRMED"));
    }

    @Test
    @DisplayName("shouldRejectASuggestionAndRefuseToConfirmItAfterwards")
    void shouldRejectASuggestionAndRefuseToConfirmItAfterwards() throws Exception {
        var alice = newUser();
        String suggestionId = suggestionId(submitRemember(alice, "Avoid slow ballads."));

        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/reject").with(alice.login()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/reject").with(csrf()).with(alice.login()))
                .andExpect(status().isNoContent());
        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/reject").with(csrf()).with(alice.login()))
                .andExpect(status().isNoContent());
        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/confirm").with(csrf()).with(alice.login()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CONFLICT"))
                .andExpect(content().string(not(containsString("Avoid slow ballads"))));

        mockMvc.perform(get(PREFERENCES).with(alice.login()))
                .andExpect(jsonPath("$.memories", hasSize(0)));
        mockMvc.perform(get(SUGGESTIONS).with(alice.login()))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @DisplayName("shouldNotLetOneUserDecideAnotherUsersSuggestion")
    void shouldNotLetOneUserDecideAnotherUsersSuggestion() throws Exception {
        var alice = newUser();
        var bob = newUser();
        String suggestionId = suggestionId(submitRemember(alice, "Alice's private preference."));

        mockMvc.perform(get(SUGGESTIONS).with(bob.login()))
                .andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/confirm").with(csrf()).with(bob.login()))
                .andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("Alice's private"))));
        mockMvc.perform(post(SUGGESTIONS + "/" + suggestionId + "/reject").with(csrf()).with(bob.login()))
                .andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("Alice's private"))));
        mockMvc.perform(get(SUGGESTIONS).with(alice.login()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].confirmationStatus").value("PENDING"));
    }

    @Test
    @DisplayName("shouldIgnoreUserIdSuppliedInFeedbackBody")
    void shouldIgnoreUserIdSuppliedInFeedbackBody() throws Exception {
        var alice = newUser();
        var bob = newUser();

        mockMvc.perform(post(FEEDBACK).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId": "%s", "satisfied": true,
                                 "rememberThis": "Written by Alice."}
                                """.formatted(bob.userId().value())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestion.confirmationStatus").value("PENDING"));

        mockMvc.perform(get(SUGGESTIONS).with(bob.login())).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(get(SUGGESTIONS).with(alice.login()))
                .andExpect(jsonPath("$[0].content").value("Written by Alice."));
    }

    @Test
    @DisplayName("shouldRejectInvalidFeedbackAndBlankRememberThisCreatesNothing")
    void shouldRejectInvalidFeedbackAndBlankRememberThisCreatesNothing() throws Exception {
        var alice = newUser();

        mockMvc.perform(post(FEEDBACK).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(FEEDBACK).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"satisfied\": true, \"comment\": \"%s\"}".formatted("x".repeat(1001))))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("xxxx"))));
        mockMvc.perform(post(FEEDBACK).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"satisfied\": true, \"rememberThis\": \"%s\"}".formatted("y".repeat(501))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(FEEDBACK).with(csrf()).with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"satisfied\": true, \"rememberThis\": \"   \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestion").value(nullValue()));
        mockMvc.perform(post(SUGGESTIONS + "/not-a-uuid/confirm").with(csrf()).with(alice.login()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(SUGGESTIONS + "/" + UUID.randomUUID() + "/confirm").with(csrf()).with(alice.login()))
                .andExpect(status().isNotFound());
    }

    private MvcResult submitRemember(TestUser user, String text) throws Exception {
        return mockMvc.perform(post(FEEDBACK).with(csrf()).with(user.login()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"satisfied\": true, \"rememberThis\": \"%s\"}".formatted(text)))
                .andExpect(status().isOk())
                .andReturn();
    }

    private static String suggestionId(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.suggestion.id");
    }

    private void saveOnboarding(TestUser user, String freeText) throws Exception {
        mockMvc.perform(put(PREFERENCES + "/profile").with(csrf()).with(user.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"freeTextPreferences\": [\"%s\"]}".formatted(freeText)))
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
