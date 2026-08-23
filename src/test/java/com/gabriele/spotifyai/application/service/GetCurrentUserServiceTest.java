package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.shared.DomainId;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetCurrentUserService")
class GetCurrentUserServiceTest {

    @Mock
    private CurrentUserPort currentUserPort;

    @Mock
    private UserRepositoryPort userRepositoryPort;

    @InjectMocks
    private GetCurrentUserService getCurrentUserService;

    @Test
    @DisplayName("shouldReturnAuthenticatedUser")
    void shouldReturnAuthenticatedUser() {
        UserId userId = UserId.of(UUID.randomUUID().toString());
        User user = User.builder()
                .id(userId)
                .spotifyUserId("user-123")
                .displayName("Test User")
                .profileImageUrl("https://i.scdn.co/image/example")
                .oauthToken(new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer"))
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));

        var result = getCurrentUserService.getCurrentUser();

        assertThat(result.userId()).isEqualTo(userId);
        assertThat(result.profile().spotifyUserId()).isEqualTo("user-123");
        assertThat(result.profile().displayName()).isEqualTo("Test User");
    }
}
