package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.UserPreferenceProfile;

import java.util.List;
import java.util.Optional;

/**
 * The authenticated user's stored preferences.
 *
 * @param profile                structured profile, empty if the user never saved one
 * @param confirmedMemories      confirmed free-text memories, oldest first
 * @param pendingSuggestionCount suggestions awaiting the user's confirmation
 */
public record UserPreferencesResult(
        Optional<UserPreferenceProfile> profile,
        List<PreferenceMemory> confirmedMemories,
        long pendingSuggestionCount) {
}
