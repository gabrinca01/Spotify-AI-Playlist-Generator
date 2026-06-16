package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for {@link UserJpaRepository}.
 */
@DisplayName("UserJpaRepository Integration")
class UserJpaRepositoryIntegrationTest extends AbstractPersistenceIntegrationTest {

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Test
    @DisplayName("shouldSaveAndFindUserBySpotifyUserId")
    void shouldSaveAndFindUserBySpotifyUserId() {
        // TODO: create UserEntity, save, findBySpotifyUserId, assert
    }

    @Test
    @DisplayName("shouldEnforceUniqueSpotifyUserIdConstraint")
    void shouldEnforceUniqueSpotifyUserIdConstraint() {
        // TODO: verify constraint violation on duplicate spotify_user_id
    }
}
