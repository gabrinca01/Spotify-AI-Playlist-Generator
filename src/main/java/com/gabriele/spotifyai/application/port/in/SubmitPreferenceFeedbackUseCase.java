package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.command.SubmitPreferenceFeedbackCommand;
import com.gabriele.spotifyai.application.dto.result.PreferenceFeedbackResult;

/**
 * Inbound port for satisfaction feedback. Separate from profile management because
 * feedback does not change the structured profile and must not persist the comment.
 */
public interface SubmitPreferenceFeedbackUseCase {

    /**
     * Records aggregate satisfaction and, when {@code rememberThis} is present, a
     * pending preference suggestion owned by the authenticated user.
     */
    PreferenceFeedbackResult submit(SubmitPreferenceFeedbackCommand command);
}
