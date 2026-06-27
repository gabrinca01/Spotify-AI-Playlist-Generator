package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.in.GetCurrentUserUseCase;
import com.gabriele.spotifyai.application.port.out.SpotifyProfilePort;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Application service implementing {@link GetCurrentUserUseCase}.
 *
 * <p>Delegates profile retrieval to {@link SpotifyProfilePort} without
 * knowledge of OAuth tokens or HTTP details.
 */
@Service
@RequiredArgsConstructor
public class GetCurrentUserService implements GetCurrentUserUseCase {

    private final SpotifyProfilePort spotifyProfilePort;

    @Override
    public AuthenticatedUser getCurrentUser() {
        return AuthenticatedUser.of(spotifyProfilePort.fetchCurrentUserProfile());
    }
}
