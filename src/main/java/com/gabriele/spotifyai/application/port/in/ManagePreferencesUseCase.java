package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.command.SavePreferenceProfileCommand;
import com.gabriele.spotifyai.application.dto.result.UserPreferencesResult;

/**
 * Inbound port for the authenticated user's own preferences. No method takes a user ID:
 * the owner is always the current authenticated user.
 */
public interface ManagePreferencesUseCase {

    UserPreferencesResult getPreferences();

    /**
     * Replaces the structured profile and stores any onboarding free text as confirmed
     * memories. Free text identical to an existing confirmed memory is skipped.
     *
     * @param command form contents
     * @return preferences after the save
     */
    UserPreferencesResult saveProfile(SavePreferenceProfileCommand command);

    /**
     * Deletes the profile and every preference memory of the current user.
     */
    void deleteAllPreferences();
}
