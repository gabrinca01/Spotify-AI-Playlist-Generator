package com.gabriele.spotifyai.domain.shared;

import java.util.Objects;
import java.util.UUID;

/**
 * Base type for strongly-typed domain identifiers.
 *
 * <p>Prevents primitive obsession and ensures type-safe identity comparisons
 * across aggregate boundaries.
 *
 * @param value the underlying UUID value
 */
public record DomainId(UUID value) {

    public DomainId {
        Objects.requireNonNull(value, "Domain ID value must not be null");
    }

    /**
     * Generates a new random domain identifier.
     *
     * @return a new {@link DomainId}
     */
    public static DomainId generate() {
        return new DomainId(UUID.randomUUID());
    }

    /**
     * Reconstructs a domain identifier from its string representation.
     *
     * @param id the UUID string
     * @return a {@link DomainId}
     */
    public static DomainId of(String id) {
        return new DomainId(UUID.fromString(id));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
