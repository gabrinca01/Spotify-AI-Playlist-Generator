package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.result.PreferenceIndexingOutcome;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;

/**
 * Indexes one confirmed preference memory.
 *
 * <p>The owner is the user stored on the memory. The method does not accept a user id.
 * Pending and rejected text is never sent to the embedding provider.
 */
public interface IndexPreferenceMemoryUseCase {

    /**
     * Claims, embeds and stores one memory, or reports why that did not happen.
     * A provider or storage failure is recorded as {@code FAILED} and then rethrown.
     *
     * @param memoryId canonical memory to index
     * @return how the call finished when it did not fail
     */
    PreferenceIndexingOutcome index(PreferenceMemoryId memoryId);
}
