package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * API response for {@code GET /api/v1/csrf}.
 */
@Schema(description = "CSRF token for state-changing requests")
public record CsrfTokenResponse(
        @Schema(description = "Request header that must carry the token", example = "X-XSRF-TOKEN") String headerName,
        @Schema(description = "Form parameter alternative for HTML form posts", example = "_csrf") String parameterName,
        @Schema(description = "Masked token value; a new masking is returned on every call") String token) {
}
