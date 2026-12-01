package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.infrastructure.web.dto.response.CsrfTokenResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Issues the CSRF token to JavaScript clients, e.g. right after login or logout, or when the
 * frontend runs on an origin that cannot read the {@code XSRF-TOKEN} cookie.
 *
 * <p>Public and session-independent: the token alone grants nothing without the matching cookie,
 * and the response contains no session or OAuth data.
 */
@Tag(name = "Auth", description = "OAuth2 authentication helpers")
@RestController
@RequestMapping("/api/v1/csrf")
public class CsrfController {

    @Operation(summary = "Get CSRF token",
            description = "Returns a CSRF token to send in the given header on POST/PUT/PATCH/DELETE requests")
    @ApiResponse(responseCode = "200", description = "Token issued; the XSRF-TOKEN cookie is set if missing")
    @GetMapping
    public CsrfTokenResponse csrfToken(CsrfToken csrfToken) {
        return new CsrfTokenResponse(csrfToken.getHeaderName(), csrfToken.getParameterName(), csrfToken.getToken());
    }
}
