package com.gabriele.spotifyai.application.port.out;

import com.gabriele.spotifyai.domain.preference.UserPreferenceProfile;
import com.gabriele.spotifyai.domain.user.UserId;

import java.util.Optional;

/**
 * Outbound port for structured preference profiles. Every method is scoped by the owner's
 * {@link UserId}; there is no way to load a profile without knowing whose it is.
 */
public interface UserPreferenceProfileRepositoryPort {

    Optional<UserPreferenceProfile> findByUserId(UserId userId);

    /**
     * Inserts the profile or replaces the existing one for the same user. Implementations
     * must guarantee at most one profile per user, also under concurrent calls, and must
     * keep the original {@code createdAt} on update.
     *
     * @param profile profile to store
     * @return the stored profile
     */
    UserPreferenceProfile upsert(UserPreferenceProfile profile);

    void deleteByUserId(UserId userId);
}
