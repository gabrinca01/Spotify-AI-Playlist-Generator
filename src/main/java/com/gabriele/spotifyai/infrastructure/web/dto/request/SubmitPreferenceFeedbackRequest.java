package com.gabriele.spotifyai.infrastructure.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Satisfaction feedback. There is deliberately no user ID field.
 *
 * <p>{@code comment} is validated here and then discarded. It is not mapped into the
 * application command, so it cannot be stored, logged, or turned into a preference.
 */
@Schema(description = "Satisfaction feedback with an optional preference to remember")
public record SubmitPreferenceFeedbackRequest(
        @NotNull(message = "must be provided")
        @Schema(example = "false")
        Boolean satisfied,

        @Size(max = 1000, message = "must be at most 1000 characters")
        @Schema(description = "General comment. Accepted and discarded; never stored.",
                example = "The playlist contained too many slow songs.",
                maxLength = 1000,
                nullable = true)
        String comment,

        @Size(max = 500, message = "must be at most 500 characters")
        @Schema(description = "Preference the user wants remembered. Stored as a pending suggestion.",
                example = "I prefer energetic music when exercising.",
                maxLength = 500,
                nullable = true)
        String rememberThis) {
}
