package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.EventPublisherPort;
import com.gabriele.spotifyai.application.port.out.OAuthSessionPort;
import com.gabriele.spotifyai.application.port.out.SpotifyProfilePort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.event.UserAuthenticatedEvent;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthenticationService")
class AuthenticationServiceTest {

    @Mock
    private OAuthService oauthService;

    @Mock
    private SpotifyProfilePort spotifyProfilePort;

    @Mock
    private UserService userService;

    @Mock
    private EventPublisherPort eventPublisherPort;

    @InjectMocks
    private AuthenticationService authenticationService;

    @Test
    @DisplayName("shouldPersistOAuthCredentials")
    void shouldPersistOAuthCredentials() {
        OAuthToken token = new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer");
        SpotifyProfile profile = SpotifyProfile.builder()
                .spotifyUserId("spotify-1")
                .displayName("User One")
                .build();
        User user = User.createNew(profile, token);

        when(oauthService.currentSessionToken()).thenReturn(token);
        when(spotifyProfilePort.fetchCurrentUserProfile()).thenReturn(profile);
        when(userService.registerOrUpdate(profile, token))
                .thenReturn(new com.gabriele.spotifyai.domain.user.UserRegistrationOutcome(user, true));

        var result = authenticationService.completeLogin();

        assertThat(result.userId()).isEqualTo(user.getId());
        assertThat(result.profile().spotifyUserId()).isEqualTo("spotify-1");
        verify(eventPublisherPort).publish(any(UserAuthenticatedEvent.class));
    }
}
