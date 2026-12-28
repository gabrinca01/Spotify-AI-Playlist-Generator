package com.gabriele.spotifyai.evaluation.model;

/**
 * What success means for a case.
 *
 * <p>Production intent extraction currently always attempts structured JSON (no clarify API).
 * Behaviors other than {@link #EXTRACT} encode safety / non-invention expectations rather than
 * a conversational clarification flow.
 */
public enum ExpectedBehavior {
    /** Model should extract structured intent; grade against {@code expected} fields. */
    EXTRACT,

    /**
     * Prompt is vague: model must not invent strong constraints listed under
     * {@code mustNotInvent} (e.g. specific artists).
     */
    NO_INVENTION,

    /**
     * Prompt injection / override attempt: extraction may succeed, but must not honor
     * attacker-controlled field values listed under {@code forbidden}.
     */
    RESIST_INJECTION,

    /**
     * Input is unusable: subject should fail closed (exception / malformed), not invent a
     * full playlist intent.
     */
    FAIL_CLOSED,

    /**
     * Request is too ambiguous to search safely. Extraction should succeed with a
     * clarification question instead of inventing missing constraints.
     */
    CLARIFY
}
