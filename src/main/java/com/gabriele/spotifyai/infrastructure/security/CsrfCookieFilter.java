package com.gabriele.spotifyai.infrastructure.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Resolves the deferred CSRF token on every request so that {@code CookieCsrfTokenRepository}
 * writes the {@code XSRF-TOKEN} cookie whenever the browser does not have one — including the
 * first request after login or logout, when Spring Security has just cleared it.
 *
 * <p>Not a Spring bean on purpose: it is added to the security filter chain only, so the
 * servlet container does not register it a second time.
 */
public class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken != null) {
            csrfToken.getToken();
        }
        filterChain.doFilter(request, response);
    }
}
