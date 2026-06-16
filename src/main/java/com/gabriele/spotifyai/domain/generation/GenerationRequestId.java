package com.gabriele.spotifyai.domain.generation;

import com.gabriele.spotifyai.domain.shared.DomainId;

/**
 * Strongly-typed identifier for a playlist generation request.
 *
 * @param value the underlying domain ID
 */
public record GenerationRequestId(DomainId value) {

    /**
     * Generates a new generation request identifier.
     *
     * @return a new {@link GenerationRequestId}
     */
    public static GenerationRequestId generate() {
        return new GenerationRequestId(DomainId.generate());
    }

    /**
     * Reconstructs from string form.
     *
     * @param id the UUID string
     * @return a {@link GenerationRequestId}
     */
    public static GenerationRequestId of(String id) {
        return new GenerationRequestId(DomainId.of(id));
    }
}
