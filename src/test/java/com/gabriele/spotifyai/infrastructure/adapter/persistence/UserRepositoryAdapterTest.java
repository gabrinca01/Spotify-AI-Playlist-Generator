package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.TokenEncryptionPort;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.UserPersistenceMapper;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserRepositoryAdapter")
class UserRepositoryAdapterTest {

    @Mock
    private UserJpaRepository userJpaRepository;

    @Mock
    private TokenEncryptionPort tokenEncryptionPort;

    private UserRepositoryAdapter userRepositoryAdapter;

    @BeforeEach
    void setUp() {
        UserPersistenceMapper mapper = Mappers.getMapper(UserPersistenceMapper.class);
        userRepositoryAdapter = new UserRepositoryAdapter(userJpaRepository, mapper, tokenEncryptionPort);
    }

    @Test
    @DisplayName("shouldEncryptTokensBeforePersistence")
    void shouldEncryptTokensBeforePersistence() {
        User user = User.createNew(
                SpotifyProfile.builder()
                        .spotifyUserId("spotify-encrypt")
                        .displayName("Encrypt Test")
                        .build(),
                new OAuthToken("plain-access", "plain-refresh", Instant.now().plusSeconds(3600), "Bearer"));

        when(tokenEncryptionPort.encrypt("plain-access")).thenReturn("enc-access");
        when(tokenEncryptionPort.encrypt("plain-refresh")).thenReturn("enc-refresh");
        when(tokenEncryptionPort.decrypt("enc-access")).thenReturn("plain-access");
        when(tokenEncryptionPort.decrypt("enc-refresh")).thenReturn("plain-refresh");
        when(userJpaRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        User saved = userRepositoryAdapter.save(user);

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userJpaRepository).save(captor.capture());
        assertThat(captor.getValue().getAccessToken()).isEqualTo("enc-access");
        assertThat(captor.getValue().getRefreshToken()).isEqualTo("enc-refresh");
        assertThat(saved.getOauthToken().accessToken()).isEqualTo("plain-access");
    }
}
