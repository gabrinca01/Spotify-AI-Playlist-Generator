package com.gabriele.spotifyai.application.dto.query;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Builder;

/**
 * Query DTO for retrieving user generation history.
 *
 * @param userId authenticated user ID
 * @param page   zero-based page number
 * @param size   page size
 */
@Builder
public record GetUserHistoryQuery(
        @NotBlank String userId,
        @Min(0) int page,
        @Min(1) @Max(100) int size) {
}
