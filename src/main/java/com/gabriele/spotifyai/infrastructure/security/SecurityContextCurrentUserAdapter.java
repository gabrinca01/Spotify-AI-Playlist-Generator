package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Resolves the current application user from the Spring Security context.
 */
@Component
@Profile("!test")
@RequiredArgsConstructor
public class SecurityContextCurrentUserAdapter implements CurrentUserPort {

    @Override
    public UserId getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new UnauthorizedException("Authentication required");
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof ApplicationUserPrincipal applicationUser) {
            return applicationUser.getUserId();
        }
        throw new UnauthorizedException("Application user principal not available — please log in again");
    }
}
