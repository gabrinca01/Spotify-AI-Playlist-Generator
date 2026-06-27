package com.gabriele.spotifyai.infrastructure.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Redirects {@code localhost} to {@code 127.0.0.1} for local Spotify OAuth.
 *
 * <p>Spotify requires redirect URIs on {@code 127.0.0.1}, not {@code localhost}.
 * OAuth PKCE stores the code verifier in the HTTP session on the host that started
 * login; if the user opens {@code localhost} but Spotify callbacks to {@code 127.0.0.1},
 * the session (and verifier) are missing and token exchange fails.
 */
@Component
@Profile("!test")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LoopbackHostRedirectFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if ("localhost".equalsIgnoreCase(request.getServerName())) {
            String query = request.getQueryString();
            String target = "http://127.0.0.1:" + request.getServerPort()
                    + request.getRequestURI()
                    + (query != null ? "?" + query : "");
            response.sendRedirect(target);
            return;
        }
        filterChain.doFilter(request, response);
    }
}
