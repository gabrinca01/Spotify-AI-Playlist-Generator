package com.gabriele.spotifyai.infrastructure.web.dto.request;

import com.gabriele.spotifyai.domain.preference.EnergyLevel;
import com.gabriele.spotifyai.domain.preference.ExplicitContentPreference;
import com.gabriele.spotifyai.domain.preference.InstrumentalPreference;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Onboarding / preference form submission. Submitting it is the user's explicit
 * confirmation of every value, including free text.
 *
 * <p>There is deliberately no user ID field: the owner is the authenticated user.
 */
@Schema(description = "Structured preferences and optional free-text preferences")
public record SavePreferenceProfileRequest(
        @Size(max = 10, message = "At most 10 genres")
        @Schema(example = "[\"alternative rock\", \"indie rock\"]")
        List<@NotBlank @Size(max = 40) String> preferredGenres,

        @Size(max = 8, message = "At most 8 decades")
        @Schema(example = "[1990, 2000]")
        List<@NotNull Integer> preferredDecades,

        @Size(max = 10, message = "At most 10 moods")
        @Schema(example = "[\"atmospheric\"]")
        List<@NotBlank @Size(max = 40) String> preferredMoods,

        @Schema(example = "MEDIUM", nullable = true)
        EnergyLevel energy,

        @Schema(example = "NEUTRAL", nullable = true)
        InstrumentalPreference instrumental,

        @Schema(example = "ALLOW", nullable = true)
        ExplicitContentPreference explicitContent,

        @Size(max = 5, message = "At most 5 free-text preferences per submission")
        @Schema(example = "[\"I enjoy atmospheric music and generally avoid slow ballads.\"]")
        List<@NotBlank @Size(max = 500) String> freeTextPreferences) {
}
