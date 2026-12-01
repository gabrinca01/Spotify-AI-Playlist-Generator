package com.gabriele.spotifyai.application.port.out;

/**
 * Aggregate counters for preference feedback. Implementations must not attach user
 * identifiers, comments, or preference text as labels: those values are high-cardinality
 * and sensitive, and a counter only needs totals.
 *
 * <p>The port exists so the application service can record metrics without depending on
 * the infrastructure package, where Micrometer lives.
 */
public interface PreferenceFeedbackMetricsPort {

    /** One accepted feedback submission, plus the satisfied or unsatisfied counter. */
    void recordSubmission(boolean satisfied);

    /** A new pending suggestion row was inserted. */
    void recordSuggestionCreated();

    /** A pending suggestion transitioned to confirmed. */
    void recordSuggestionConfirmed();

    /** A pending suggestion transitioned to rejected. */
    void recordSuggestionRejected();
}
