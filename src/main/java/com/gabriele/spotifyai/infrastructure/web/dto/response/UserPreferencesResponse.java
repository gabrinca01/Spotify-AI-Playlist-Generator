package com.gabriele.spotifyai.infrastructure.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/**
 * API response for the authenticated user's preferences.
 */
@Schema(description = "Stored preferences of the authenticated user")
public record UserPreferencesResponse(
        @Schema(description = "Structured profile, null if never saved", nullable = true)
        Profile profile,
        @Schema(description = "Confirmed free-text preferences, oldest first")
        List<Memory> memories,
        @Schema(description = "Suggestions awaiting confirmation")
        long pendingSuggestionCount) {

    public record Profile(
            List<String> preferredGenres,
            List<Integer> preferredDecades,
            List<String> preferredMoods,
            String energy,
            String instrumental,
            String explicitContent,
            Instant updatedAt) {
    }

    public record Memory(
            String id,
            String content,
            String origin,
            String confirmationStatus,
            String indexingStatus,
            Instant createdAt,
            Instant updatedAt) {
    }
}
