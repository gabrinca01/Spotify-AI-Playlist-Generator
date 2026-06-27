package com.gabriele.spotifyai.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Logs successful Spotify OAuth login without exposing tokens.
 */
@Slf4j
@Component
public class OAuth2LoginSuccessHandler implements AuthenticationSuccessHandler {

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException {
        log.info("OAuth login success: principal={} sessionId={}",
                authentication.getName(),
                request.getSession(false) != null ? request.getSession(false).getId() : "none");
        response.sendRedirect("/?logged_in=true");
    }
}
