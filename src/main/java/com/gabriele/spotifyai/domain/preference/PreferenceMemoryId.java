package com.gabriele.spotifyai.domain.preference;

import com.gabriele.spotifyai.domain.shared.DomainId;

/**
 * Strongly-typed identifier for a {@link PreferenceMemory}.
 *
 * @param value the underlying domain ID
 */
public record PreferenceMemoryId(DomainId value) {

    /**
     * Generates a new preference memory identifier.
     *
     * @return a new {@link PreferenceMemoryId}
     */
    public static PreferenceMemoryId generate() {
        return new PreferenceMemoryId(DomainId.generate());
    }

    /**
     * Reconstructs from string form.
     *
     * @param id the UUID string
     * @return a {@link PreferenceMemoryId}
     */
    public static PreferenceMemoryId of(String id) {
        return new PreferenceMemoryId(DomainId.of(id));
    }
}
