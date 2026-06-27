package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.SpotifyProfilePort;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetCurrentUserService")
class GetCurrentUserServiceTest {

    @Mock
    private SpotifyProfilePort spotifyProfilePort;

    @InjectMocks
    private GetCurrentUserService getCurrentUserService;

    @Test
    @DisplayName("shouldReturnAuthenticatedUserProfile")
    void shouldReturnAuthenticatedUserProfile() {
        var profile = SpotifyProfile.builder()
                .spotifyUserId("user-123")
                .displayName("Test User")
                .profileImageUrl("https://i.scdn.co/image/example")
                .build();
        when(spotifyProfilePort.fetchCurrentUserProfile()).thenReturn(profile);

        var result = getCurrentUserService.getCurrentUser();

        assertThat(result.profile().spotifyUserId()).isEqualTo("user-123");
        assertThat(result.profile().displayName()).isEqualTo("Test User");
    }
}
