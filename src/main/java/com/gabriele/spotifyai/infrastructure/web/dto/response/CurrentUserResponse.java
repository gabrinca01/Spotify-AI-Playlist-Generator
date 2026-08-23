package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * API response for {@code GET /api/v1/users/me}.
 */
@Builder
@Schema(description = "Authenticated Spotify user profile")
public record CurrentUserResponse(
        @Schema(description = "Internal application user ID") String id,
        @Schema(description = "Spotify user ID") String spotifyUserId,
        @Schema(description = "Display name on Spotify") String displayName,
        @Schema(description = "Email address (requires user-read-email scope)") String email,
        @Schema(description = "Country code (requires user-read-private scope)") String country,
        @Schema(description = "Profile image URL") String profileImageUrl) {
}
