package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * One preference suggestion or confirmed memory visible to its owner.
 * {@code confirmedAt} is set only after the user confirms it.
 */
@Schema(description = "A free-text preference suggestion")
public record PreferenceSuggestionResponse(
        String id,
        String content,
        String origin,
        String confirmationStatus,
        Instant createdAt,
        @Schema(nullable = true)
        Instant confirmedAt) {
}
