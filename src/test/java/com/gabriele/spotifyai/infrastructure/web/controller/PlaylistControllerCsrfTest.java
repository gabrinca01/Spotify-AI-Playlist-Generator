package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.port.in.GeneratePlaylistUseCase;
import com.gabriele.spotifyai.infrastructure.config.WebConfig;
import com.gabriele.spotifyai.infrastructure.config.properties.CorsProperties;
import com.gabriele.spotifyai.infrastructure.security.ApiAuthenticationEntryPoint;
import com.gabriele.spotifyai.infrastructure.security.OAuth2LoginFailureHandler;
import com.gabriele.spotifyai.infrastructure.security.SecurityConfig;
import com.gabriele.spotifyai.infrastructure.security.SpotifyOAuthService;
import com.gabriele.spotifyai.infrastructure.security.TestOAuthLoginSuccessHandler;
import com.gabriele.spotifyai.infrastructure.web.mapper.WebDtoMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CSRF enforcement on an API POST endpoint with the production {@link SecurityConfig}.
 */
@WebMvcTest(PlaylistController.class)
@Import({
        WebConfig.class,
        SecurityConfig.class,
        ApiAuthenticationEntryPoint.class,
        OAuth2LoginFailureHandler.class,
        TestOAuthLoginSuccessHandler.class
})
@EnableConfigurationProperties(CorsProperties.class)
@ActiveProfiles("test")
@DisplayName("PlaylistController CSRF")
class PlaylistControllerCsrfTest {

    private static final String GENERATE = "/api/v1/playlists/generate";
    private static final String VALID_BODY = "{\"prompt\": \"Upbeat indie rock for a morning run\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private GeneratePlaylistUseCase generatePlaylistUseCase;

    @MockBean
    private SpotifyOAuthService spotifyOAuthService;

    @MockBean
    private WebDtoMapper webDtoMapper;

    @Test
    @DisplayName("shouldRejectAuthenticatedPostWithoutCsrfToken")
    @WithMockUser
    void shouldRejectAuthenticatedPostWithoutCsrfToken() throws Exception {
        mockMvc.perform(post(GENERATE).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        verify(generatePlaylistUseCase, never()).generate(any());
    }

    @Test
    @DisplayName("shouldRejectAuthenticatedPostWithInvalidCsrfToken")
    @WithMockUser
    void shouldRejectAuthenticatedPostWithInvalidCsrfToken() throws Exception {
        mockMvc.perform(post(GENERATE).with(csrf().asHeader().useInvalidToken())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        verify(generatePlaylistUseCase, never()).generate(any());
    }

    @Test
    @DisplayName("shouldAcceptAuthenticatedPostWithValidCsrfToken")
    @WithMockUser
    void shouldAcceptAuthenticatedPostWithValidCsrfToken() throws Exception {
        mockMvc.perform(post(GENERATE).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("shouldStillValidateBodyWhenCsrfTokenIsValid")
    @WithMockUser
    void shouldStillValidateBodyWhenCsrfTokenIsValid() throws Exception {
        mockMvc.perform(post(GENERATE).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"prompt\": \"short\"}"))
                .andExpect(status().isBadRequest());
    }
}
