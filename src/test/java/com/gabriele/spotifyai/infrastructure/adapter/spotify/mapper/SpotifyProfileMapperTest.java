package com.gabriele.spotifyai.infrastructure.adapter.spotify.mapper;

import com.gabriele.spotifyai.infrastructure.adapter.spotify.dto.SpotifyUserProfileResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("SpotifyProfileMapper")
class SpotifyProfileMapperTest {

    private final SpotifyProfileMapper mapper = new SpotifyProfileMapper();

    @Test
    @DisplayName("shouldMapSpotifyUserProfileResponseToDomain")
    void shouldMapSpotifyUserProfileResponseToDomain() {
        var response = new SpotifyUserProfileResponse(
                "abc123",
                "Gabriele",
                null,
                null,
                List.of(new SpotifyUserProfileResponse.SpotifyImageObject(
                        "https://i.scdn.co/image/large", 300, 300)));

        var profile = mapper.toDomain(response);

        assertThat(profile.spotifyUserId()).isEqualTo("abc123");
        assertThat(profile.displayName()).isEqualTo("Gabriele");
        assertThat(profile.profileImageUrl()).isEqualTo("https://i.scdn.co/image/large");
    }
}
