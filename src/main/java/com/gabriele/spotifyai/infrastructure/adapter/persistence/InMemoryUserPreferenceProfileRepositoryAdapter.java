package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.UserPreferenceProfileRepositoryPort;
import com.gabriele.spotifyai.domain.preference.UserPreferenceProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory {@link UserPreferenceProfileRepositoryPort} for the {@code test} profile.
 * Keyed by user, mirroring the one-profile-per-user primary key in PostgreSQL.
 */
@Profile("test")
@Primary
@Component
public class InMemoryUserPreferenceProfileRepositoryAdapter implements UserPreferenceProfileRepositoryPort {

    private final Map<UserId, UserPreferenceProfile> byUserId = new ConcurrentHashMap<>();

    @Override
    public Optional<UserPreferenceProfile> findByUserId(UserId userId) {
        return Optional.ofNullable(byUserId.get(userId));
    }

    @Override
    public UserPreferenceProfile upsert(UserPreferenceProfile profile) {
        return byUserId.merge(profile.userId(), profile, (existing, replacement) -> new UserPreferenceProfile(
                existing.userId(), replacement.preferences(), existing.createdAt(), replacement.updatedAt()));
    }

    @Override
    public void deleteByUserId(UserId userId) {
        byUserId.remove(userId);
    }
}
