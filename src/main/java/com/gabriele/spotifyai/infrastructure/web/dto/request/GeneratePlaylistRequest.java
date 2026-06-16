package com.gabriele.spotifyai.infrastructure.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * API request DTO for playlist generation.
 *
 * @param prompt natural language playlist request
 */
@Schema(description = "Request to generate a new AI-powered playlist")
public record GeneratePlaylistRequest(
        @NotBlank(message = "Prompt is required")
        @Size(min = 10, max = 2000, message = "Prompt must be between 10 and 2000 characters")
        @Schema(description = "Natural language playlist description",
                example = "Create a 2-hour rock playlist from the late 80s")
        String prompt) {
}
