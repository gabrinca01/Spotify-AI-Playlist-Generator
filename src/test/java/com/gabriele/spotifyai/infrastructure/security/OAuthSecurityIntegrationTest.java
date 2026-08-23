package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.application.port.in.GetCurrentUserUseCase;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "oauth"})
@DisplayName("OAuth Security Integration")
class OAuthSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private GetCurrentUserUseCase getCurrentUserUseCase;

    @Test
    @DisplayName("shouldReturn401WhenUserIsUnauthenticated")
    void shouldReturn401WhenUserIsUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("shouldRedirectToSpotifyWhenAuthenticationIsRequired")
    void shouldRedirectToSpotifyWhenAuthenticationIsRequired() throws Exception {
        mockMvc.perform(get("/oauth2/authorization/spotify"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString(
                        "accounts.spotify.com")));
    }

    @Test
    @DisplayName("shouldReturnAuthenticatedUserProfile")
    void shouldReturnAuthenticatedUserProfile() throws Exception {
        User user = User.createNew(
                SpotifyProfile.builder()
                        .spotifyUserId("spotify-user-1")
                        .displayName("Integration User")
                        .profileImageUrl("https://i.scdn.co/image/integration")
                        .build(),
                new OAuthToken(
                        "access",
                        "refresh",
                        java.time.Instant.now().plusSeconds(3600),
                        "Bearer"));
        when(getCurrentUserUseCase.getCurrentUser()).thenReturn(AuthenticatedUser.from(user));

        mockMvc.perform(get("/api/v1/users/me").with(oauth2Login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spotifyUserId").value("spotify-user-1"))
                .andExpect(jsonPath("$.displayName").value("Integration User"));
    }
}
