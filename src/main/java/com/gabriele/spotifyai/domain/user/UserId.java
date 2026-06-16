package com.gabriele.spotifyai.domain.user;

import com.gabriele.spotifyai.domain.shared.DomainId;

/**
 * Strongly-typed identifier for the {@link User} aggregate.
 *
 * @param value the underlying domain ID
 */
public record UserId(DomainId value) {

    /**
     * Generates a new user identifier.
     *
     * @return a new {@link UserId}
     */
    public static UserId generate() {
        return new UserId(DomainId.generate());
    }

    /**
     * Reconstructs a user identifier from string form.
     *
     * @param id the UUID string
     * @return a {@link UserId}
     */
    public static UserId of(String id) {
        return new UserId(DomainId.of(id));
    }
}
