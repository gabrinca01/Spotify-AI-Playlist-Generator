package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
        UserEntity entity = UserEntity.builder()
                .spotifyUserId("spotify-jpa-1")
                .displayName("JPA User")
                .email("jpa@example.com")
                .country("US")
                .profileImageUrl("https://i.scdn.co/image/jpa")
                .accessToken("encrypted-access-placeholder")
                .refreshToken("encrypted-refresh-placeholder")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .tokenType("Bearer")
                .build();

        userJpaRepository.save(entity);

        var found = userJpaRepository.findBySpotifyUserId("spotify-jpa-1");
        assertThat(found).isPresent();
        assertThat(found.get().getDisplayName()).isEqualTo("JPA User");
        assertThat(found.get().getCountry()).isEqualTo("US");
    }

    @Test
    @DisplayName("shouldEnforceUniqueSpotifyUserIdConstraint")
    void shouldEnforceUniqueSpotifyUserIdConstraint() {
        UserEntity first = UserEntity.builder()
                .spotifyUserId("spotify-duplicate")
                .accessToken("token-a")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .build();
        UserEntity duplicate = UserEntity.builder()
                .spotifyUserId("spotify-duplicate")
                .accessToken("token-b")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .build();

        userJpaRepository.save(first);

        assertThatThrownBy(() -> userJpaRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
