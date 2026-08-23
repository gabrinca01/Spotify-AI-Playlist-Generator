package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.application.port.in.ProcessOAuthLoginUseCase;
import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.shared.exception.AuthenticationFailedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

/**
 * Production OAuth success handler.
 *
 * <p>Delegates user provisioning to {@link ProcessOAuthLoginUseCase}, then replaces the
 * security principal with {@link ApplicationUserPrincipal} containing the internal user ID.
 */
@Slf4j
@Profile("!test")
@Component
@RequiredArgsConstructor
public class ProductionOAuthLoginSuccessHandler implements AuthenticationSuccessHandler {

    private final ProcessOAuthLoginUseCase processOAuthLoginUseCase;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException {
        try {
            AuthenticatedUser authenticatedUser = processOAuthLoginUseCase.completeLogin();
            Map<String, Object> oauthAttributes = extractOAuthAttributes(authentication);
            ApplicationUserPrincipal principal = ApplicationUserPrincipal.from(authenticatedUser, oauthAttributes);

            OAuth2AuthenticationToken updatedAuthentication = new OAuth2AuthenticationToken(
                    principal,
                    principal.getAuthorities(),
                    "spotify");
            updatedAuthentication.setDetails(authentication.getDetails());
            SecurityContextHolder.getContext().setAuthentication(updatedAuthentication);

            log.info("OAuth login success: userId={} spotifyUserId={} sessionId={}",
                    authenticatedUser.userId().value().value(),
                    authenticatedUser.profile().spotifyUserId(),
                    request.getSession(false) != null ? request.getSession(false).getId() : "none");
            response.sendRedirect("/?logged_in=true");
        } catch (AuthenticationFailedException ex) {
            log.warn("OAuth login provisioning failed: {}", ex.getMessage());
            response.sendRedirect("/?error=login_failed");
        }
    }

    private Map<String, Object> extractOAuthAttributes(Authentication authentication) {
        if (authentication.getPrincipal() instanceof OAuth2User oauthUser) {
            return oauthUser.getAttributes();
        }
        return Map.of();
    }
}
