package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
@DisplayName("UserService")
class UserServiceTest {

    @Mock
    private UserRepositoryPort userRepositoryPort;

    @InjectMocks
    private UserService userService;

    private static final SpotifyProfile PROFILE = SpotifyProfile.builder()
            .spotifyUserId("spotify-abc")
            .displayName("Alice")
            .email("alice@example.com")
            .country("IT")
            .profileImageUrl("https://i.scdn.co/image/alice")
            .build();

    private static final OAuthToken TOKEN = new OAuthToken(
            "access-token",
            "refresh-token",
            Instant.now().plusSeconds(3600),
            "Bearer");

    @Test
    @DisplayName("shouldCreateNewUserOnFirstLogin")
    void shouldCreateNewUserOnFirstLogin() {
        when(userRepositoryPort.findBySpotifyUserId("spotify-abc")).thenReturn(Optional.empty());
        when(userRepositoryPort.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var outcome = userService.registerOrUpdate(PROFILE, TOKEN);

        assertThat(outcome.newlyCreated()).isTrue();
        assertThat(outcome.user().getSpotifyUserId()).isEqualTo("spotify-abc");
        assertThat(outcome.user().getDisplayName()).isEqualTo("Alice");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepositoryPort).save(captor.capture());
        assertThat(captor.getValue().getOauthToken()).isEqualTo(TOKEN);
    }

    @Test
    @DisplayName("shouldUpdateExistingUserOnSecondLogin")
    void shouldUpdateExistingUserOnSecondLogin() {
        User existing = User.createNew(PROFILE, TOKEN);
        when(userRepositoryPort.findBySpotifyUserId("spotify-abc")).thenReturn(Optional.of(existing));
        when(userRepositoryPort.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var updatedProfile = SpotifyProfile.builder()
                .spotifyUserId("spotify-abc")
                .displayName("Alice Updated")
                .email("alice@example.com")
                .country("IT")
                .profileImageUrl("https://i.scdn.co/image/new")
                .build();
        var newToken = new OAuthToken(
                "new-access",
                "new-refresh",
                Instant.now().plusSeconds(7200),
                "Bearer");

        var outcome = userService.registerOrUpdate(updatedProfile, newToken);

        assertThat(outcome.newlyCreated()).isFalse();
        assertThat(outcome.user().getDisplayName()).isEqualTo("Alice Updated");
        assertThat(outcome.user().getOauthToken().accessToken()).isEqualTo("new-access");
    }
}
