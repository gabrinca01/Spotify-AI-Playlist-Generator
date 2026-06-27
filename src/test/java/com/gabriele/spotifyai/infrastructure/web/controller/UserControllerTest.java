package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.port.in.GetCurrentUserUseCase;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.infrastructure.web.mapper.UserWebMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class)
@Import(UserWebMapper.class)
@DisplayName("UserController")
class UserControllerTest {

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
    @DisplayName("shouldReturnAuthenticatedUserProfile")
    @WithMockUser
    void shouldReturnAuthenticatedUserProfile() throws Exception {
        when(getCurrentUserUseCase.getCurrentUser()).thenReturn(AuthenticatedUser.of(
                SpotifyProfile.builder()
                        .spotifyUserId("spotify-1")
                        .displayName("Test User")
                        .email(null)
                        .country(null)
                        .profileImageUrl("https://i.scdn.co/image/test")
                        .build()));

        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spotifyUserId").value("spotify-1"))
                .andExpect(jsonPath("$.displayName").value("Test User"))
                .andExpect(jsonPath("$.profileImageUrl").value("https://i.scdn.co/image/test"));
    }
}
