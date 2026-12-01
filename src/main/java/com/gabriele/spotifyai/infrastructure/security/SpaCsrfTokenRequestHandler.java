package com.gabriele.spotifyai.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

import java.util.function.Supplier;

/**
 * CSRF token handling for a JavaScript client on Spring Security 6.3 (which has no built-in
 * {@code csrf().spa()} configurer).
 *
 * <ul>
 *   <li>Tokens exposed to the application ({@code _csrf} request attribute, {@code GET /api/v1/csrf},
 *       generated HTML forms) are XOR-masked with a fresh random value per response, which
 *       protects them against BREACH-style compression attacks.</li>
 *   <li>The {@code X-XSRF-TOKEN} header accepts either a masked token or the raw value the
 *       frontend copied from the {@code XSRF-TOKEN} cookie.</li>
 *   <li>The {@code _csrf} form parameter accepts only masked tokens.</li>
 * </ul>
 *
 * <p>Whatever the form, the decoded value must equal the token stored in the CSRF cookie;
 * {@code CsrfFilter} performs that comparison.
 */
public final class SpaCsrfTokenRequestHandler extends CsrfTokenRequestAttributeHandler {

    private final CsrfTokenRequestHandler xorHandler = new XorCsrfTokenRequestAttributeHandler();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
        xorHandler.handle(request, response, csrfToken);
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        String masked = xorHandler.resolveCsrfTokenValue(request, csrfToken);
        if (masked != null || !StringUtils.hasText(request.getHeader(csrfToken.getHeaderName()))) {
            return masked;
        }
        return super.resolveCsrfTokenValue(request, csrfToken);
    }
}
