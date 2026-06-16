package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.port.in.GeneratePlaylistUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Web layer tests for {@link PlaylistController}.
 *
 * <p>Uses @WebMvcTest for slice testing — mocks use cases, tests HTTP contract.
 */
@WebMvcTest(PlaylistController.class)
@DisplayName("PlaylistController Web")
class PlaylistControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private GeneratePlaylistUseCase generatePlaylistUseCase;

    @Test
    @DisplayName("shouldReturn201WhenPlaylistGenerated")
    @WithMockUser
    void shouldReturn201WhenPlaylistGenerated() {
        // TODO: mock use case, POST /api/v1/playlists/generate, verify 201
    }

    @Test
    @DisplayName("shouldReturn400WhenPromptIsTooShort")
    @WithMockUser
    void shouldReturn400WhenPromptIsTooShort() {
        // TODO: POST with short prompt, verify 400 and field errors
    }
}
