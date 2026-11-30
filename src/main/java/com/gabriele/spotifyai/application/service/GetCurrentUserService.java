package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.in.GetCurrentUserUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Application service implementing {@link GetCurrentUserUseCase}.
 *
 * <p>Loads the authenticated user from local persistence using the security principal.
 * No DB transaction is required for this single read.
 */
@Service
@RequiredArgsConstructor
public class GetCurrentUserService implements GetCurrentUserUseCase {

    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;

    @Override
    public AuthenticatedUser getCurrentUser() {
        var userId = currentUserPort.getCurrentUserId();
        return userRepositoryPort.findById(userId)
                .map(AuthenticatedUser::from)
                .orElseThrow(() -> new UnauthorizedException("Authenticated user not found"));
    }
}
