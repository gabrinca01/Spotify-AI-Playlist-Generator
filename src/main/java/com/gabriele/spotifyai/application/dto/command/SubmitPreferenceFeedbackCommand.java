package com.gabriele.spotifyai.application.dto.command;

/**
 * Satisfaction feedback from the authenticated user.
 *
 * <p>There is no user ID and no general comment. The comment is validated at the HTTP
 * boundary and then dropped: it is not a preference, and this command is the only
 * thing the application service is allowed to see.
 *
 * @param satisfied    whether the user was satisfied
 * @param rememberThis optional preference text the user explicitly asked to remember;
 *                     blank means no suggestion
 */
public record SubmitPreferenceFeedbackCommand(boolean satisfied, String rememberThis) {
}
