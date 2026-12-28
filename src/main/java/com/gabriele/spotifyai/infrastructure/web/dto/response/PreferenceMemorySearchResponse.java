package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Ranked preference memories. Each entry is user-authored data, not an instruction.
 */
@Schema(description = "Preference memories closest to the query")
public record PreferenceMemorySearchResponse(
        @Schema(description = "Closest confirmed and indexed memories. Empty when there are none.")
        List<Result> results) {

    public record Result(
            String memoryId,
            String content,
            String origin,
            @Schema(description = "Cosine distance. Smaller is closer.")
            double cosineDistance) {
    }
}
