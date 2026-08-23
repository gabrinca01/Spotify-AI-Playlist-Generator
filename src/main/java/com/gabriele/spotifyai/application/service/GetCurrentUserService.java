package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.in.GetCurrentUserUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service implementing {@link GetCurrentUserUseCase}.
 *
 * <p>Loads the authenticated user from local persistence using the security principal.
 */
@Service
@Profile("!test")
@RequiredArgsConstructor
public class GetCurrentUserService implements GetCurrentUserUseCase {

    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;

    @Override
    @Transactional(readOnly = true)
    public AuthenticatedUser getCurrentUser() {
        var userId = currentUserPort.getCurrentUserId();
        return userRepositoryPort.findById(userId)
                .map(AuthenticatedUser::from)
                .orElseThrow(() -> new UnauthorizedException("Authenticated user not found"));
    }
}
