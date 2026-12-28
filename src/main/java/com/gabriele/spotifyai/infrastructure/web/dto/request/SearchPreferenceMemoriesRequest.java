package com.gabriele.spotifyai.infrastructure.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A natural-language search over the authenticated user's confirmed preferences.
 * There is deliberately no user id field. The query is not stored.
 */
@Schema(description = "Search the authenticated user's confirmed preference memories")
public record SearchPreferenceMemoriesRequest(
        @NotBlank(message = "must not be blank")
        @Size(max = 500, message = "must be at most 500 characters")
        @Schema(description = "Text supplied by the signed-in user. Embedded transiently and not stored.",
                example = "I enjoy energetic music when exercising",
                maxLength = 500)
        String query,

        @Min(value = 1, message = "must be between 1 and 10")
        @Max(value = 10, message = "must be between 1 and 10")
        @Schema(description = "Maximum matches. Defaults to 5.", example = "5", minimum = "1", maximum = "10",
                nullable = true)
        Integer limit) {
}
