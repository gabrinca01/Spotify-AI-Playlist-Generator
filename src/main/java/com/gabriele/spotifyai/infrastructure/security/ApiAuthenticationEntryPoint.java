package com.gabriele.spotifyai.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Returns JSON 401 for API requests and redirects browser requests to Spotify login.
 *
 * <p>API clients receive a structured unauthorized response without an HTML login redirect.
 * Browser navigation to protected pages is redirected to the OAuth2 authorization endpoint.
 */
@Slf4j
@Component
public class ApiAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final String SPOTIFY_AUTHORIZATION_URL = "/oauth2/authorization/spotify";

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        if (isApiRequest(request)) {
            log.debug("Unauthenticated API request: method={} path={}", request.getMethod(), request.getRequestURI());
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
            return;
        }
        log.debug("Redirecting unauthenticated browser request to Spotify login");
        response.sendRedirect(request.getContextPath() + SPOTIFY_AUTHORIZATION_URL);
    }

    private boolean isApiRequest(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri.startsWith(request.getContextPath() + "/api/");
    }
}
