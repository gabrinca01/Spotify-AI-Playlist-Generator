package com.gabriele.spotifyai.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Logs Spotify OAuth login failures without exposing secrets or tokens.
 */
@Slf4j
@Component
public class OAuth2LoginFailureHandler implements AuthenticationFailureHandler {

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        String rootMessage = resolveRootMessage(exception);
        log.error("OAuth login failure: type={} path={} message={}",
                exception.getClass().getSimpleName(),
                request.getRequestURI(),
                sanitize(rootMessage),
                exception);
        response.sendRedirect("/?error=login_failed");
    }

    private static String resolveRootMessage(Throwable exception) {
        Throwable current = exception;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() != null ? current.getMessage() : exception.getMessage();
    }

    private static String sanitize(String message) {
        if (message == null) {
            return "unknown";
        }
        return message
                .replaceAll("(?i)(access_token|refresh_token|code)=[^&\\s]+", "$1=[REDACTED]")
                .replaceAll("(?i)Bearer\\s+\\S+", "Bearer [REDACTED]");
    }
}
