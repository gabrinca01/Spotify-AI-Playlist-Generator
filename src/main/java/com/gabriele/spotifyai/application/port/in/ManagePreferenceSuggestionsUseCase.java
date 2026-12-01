package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;

import java.util.List;

/**
 * Inbound port for reviewing and deciding pending preference suggestions.
 * No method takes a user ID: the owner is the authenticated user.
 */
public interface ManagePreferenceSuggestionsUseCase {

    /**
     * Pending suggestions of the authenticated user, oldest first.
     */
    List<PreferenceMemory> listPending();

    /**
     * Confirms a pending suggestion. Confirming one that is already confirmed returns
     * it unchanged. A rejected suggestion is refused.
     */
    PreferenceMemory confirm(PreferenceMemoryId id);

    /**
     * Rejects a pending suggestion. Rejecting one that is already rejected does nothing.
     * A confirmed memory is refused.
     */
    void reject(PreferenceMemoryId id);
}
