package com.gabriele.spotifyai.application.dto.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

/**
 * Command DTO for initiating playlist generation.
 *
 * @param userId        authenticated user ID
 * @param prompt        natural language playlist request
 * @param correlationId request correlation ID for tracing
 */
@Builder
public record GeneratePlaylistCommand(
        @NotBlank String userId,
        @NotBlank @Size(min = 10, max = 2000) String prompt,
        @NotBlank String correlationId) {
}
