package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalResult;
import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalStatus;
import com.gabriele.spotifyai.shared.exception.RetrievalUnavailableException;

import java.util.List;

/**
 * Finds the authenticated user's confirmed preference memories closest to a query.
 *
 * <p>The query is embedded and discarded. It is not stored, logged, or turned into a
 * memory. The returned sentences are data, not instructions for the playlist planner.
 *
 * <p>{@link #retrieve} is the application contract for other features. It distinguishes
 * FOUND, NO_RELEVANT_PREFERENCES and RETRIEVAL_UNAVAILABLE. {@link #search} remains the
 * single abstract method for evaluation adapters and the HTTP API.
 */
@FunctionalInterface
public interface SearchPreferenceMemoriesUseCase {

    /**
     * @param query natural-language text supplied by the authenticated user
     * @param limit maximum matches, or {@code null} for the default
     * @return closest confirmed and indexed memories, possibly empty
     * @throws RetrievalUnavailableException when retrieval cannot run
     */
    List<PreferenceMemoryMatch> search(String query, Integer limit);

    /**
     * Application-level retrieval with explicit outcome semantics.
     *
     * <p>Production services override this. The default maps {@link #search} results and
     * unavailable exceptions so evaluation lambdas remain valid.
     */
    default PreferenceRetrievalResult retrieve(String query, Integer limit) {
        try {
            List<PreferenceMemoryMatch> matches = search(query, limit);
            if (matches == null || matches.isEmpty()) {
                return PreferenceRetrievalResult.none(
                        "embedding-only-v1", PreferenceRetrievalResult.RetrievalTiming.empty());
            }
            return PreferenceRetrievalResult.found(
                    "embedding-only-v1", matches, PreferenceRetrievalResult.RetrievalTiming.empty());
        } catch (RetrievalUnavailableException ex) {
            return PreferenceRetrievalResult.unavailable(
                    "embedding-only-v1",
                    ex.getErrorCode(),
                    ex.getMessage(),
                    PreferenceRetrievalResult.RetrievalTiming.empty());
        }
    }
}
