package com.gabriele.spotifyai.domain.user;

/**
 * Result of registering or updating a user after Spotify OAuth login.
 *
 * @param user          the persisted user aggregate
 * @param newlyCreated  {@code true} when a new local user was created
 */
public record UserRegistrationOutcome(User user, boolean newlyCreated) {
}
