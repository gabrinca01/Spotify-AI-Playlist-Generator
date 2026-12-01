package com.gabriele.spotifyai.application.dto.result;

import com.gabriele.spotifyai.domain.preference.PreferenceMemory;

import java.util.Optional;

/**
 * Outcome of recording feedback. {@code suggestion} is present only when a pending
 * preference exists for the submitted {@code rememberThis} text, either newly created
 * or already pending for this user.
 *
 * @param suggestion pending suggestion, or empty when nothing should be remembered
 */
public record PreferenceFeedbackResult(Optional<PreferenceMemory> suggestion) {

    public PreferenceFeedbackResult {
        suggestion = suggestion == null ? Optional.empty() : suggestion;
    }

    public boolean feedbackRecorded() {
        return true;
    }
}
