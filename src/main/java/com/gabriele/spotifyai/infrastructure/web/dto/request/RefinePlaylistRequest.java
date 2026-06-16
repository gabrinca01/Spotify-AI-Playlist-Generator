package com.gabriele.spotifyai.infrastructure.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * API request DTO for playlist refinement.
 *
 * @param prompt conversational refinement prompt
 */
@Schema(description = "Request to refine an existing playlist via conversational prompt")
public record RefinePlaylistRequest(
        @NotBlank(message = "Prompt is required")
        @Size(min = 5, max = 1000, message = "Prompt must be between 5 and 1000 characters")
        @Schema(description = "Refinement instruction",
                example = "Remove slow songs and add more upbeat tracks")
        String prompt) {
}
