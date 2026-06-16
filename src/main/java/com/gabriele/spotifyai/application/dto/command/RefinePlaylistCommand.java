package com.gabriele.spotifyai.application.dto.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

/**
 * Command DTO for conversational playlist refinement.
 *
 * @param userId        authenticated user ID
 * @param playlistId    Spotify playlist ID to refine
 * @param prompt        refinement prompt
 * @param correlationId request correlation ID
 */
@Builder
public record RefinePlaylistCommand(
        @NotBlank String userId,
        @NotBlank String playlistId,
        @NotBlank @Size(min = 5, max = 1000) String prompt,
        @NotBlank String correlationId) {
}
