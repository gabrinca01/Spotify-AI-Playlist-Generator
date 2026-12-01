package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Feedback acknowledgement. The general comment is never echoed.
 */
@Schema(description = "Result of recording feedback")
public record PreferenceFeedbackResponse(
        @Schema(description = "True once the submission has been counted")
        boolean feedbackRecorded,
        @Schema(description = "Pending suggestion when rememberThis was stored or already pending",
                nullable = true)
        Suggestion suggestion) {

    public record Suggestion(
            String id,
            String confirmationStatus) {
    }
}
