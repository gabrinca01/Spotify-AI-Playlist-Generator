package com.gabriele.spotifyai.application.dto.command;

import com.gabriele.spotifyai.domain.preference.EnergyLevel;
import com.gabriele.spotifyai.domain.preference.ExplicitContentPreference;
import com.gabriele.spotifyai.domain.preference.InstrumentalPreference;
import lombok.Builder;

import java.util.List;

/**
 * Command submitted by the onboarding / preference form.
 *
 * <p>Intentionally has no user ID: the owner is always the authenticated user resolved
 * through {@code CurrentUserPort}.
 */
@Builder
public record SavePreferenceProfileCommand(
        List<String> preferredGenres,
        List<Integer> preferredDecades,
        List<String> preferredMoods,
        EnergyLevel energy,
        InstrumentalPreference instrumental,
        ExplicitContentPreference explicitContent,
        List<String> freeTextPreferences) {
}
