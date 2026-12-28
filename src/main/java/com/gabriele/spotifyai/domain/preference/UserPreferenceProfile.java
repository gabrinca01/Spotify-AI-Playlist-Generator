package com.gabriele.spotifyai.domain.preference;

import com.gabriele.spotifyai.domain.user.UserId;

import java.time.Instant;
import java.util.Objects;

/**
 * The structured preference profile of one user. There is at most one profile per user;
 * the {@link UserId} is the profile's identity.
 *
 * @param userId      owner and identity of the profile
 * @param preferences structured preferences
 * @param createdAt   first time the profile was saved
 * @param updatedAt   last time the profile was replaced
 */
public record UserPreferenceProfile(
        UserId userId,
        StructuredPreferences preferences,
        Instant createdAt,
        Instant updatedAt) {

    public UserPreferenceProfile {
        Objects.requireNonNull(userId, "User ID must not be null");
        Objects.requireNonNull(preferences, "Preferences must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
    }

    /**
     * Creates the profile state to save for a user. On update, persistence keeps the
     * original {@code createdAt}.
     *
     * @param userId      authenticated owner
     * @param preferences structured preferences
     * @return profile stamped with the current time
     */
    public static UserPreferenceProfile of(UserId userId, StructuredPreferences preferences) {
        Instant now = Instant.now();
        return new UserPreferenceProfile(userId, preferences, now, now);
    }
}
