package com.gabriele.spotifyai.domain.playlist;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("TrackId")
class TrackIdTest {

    @Test
    void shouldParseBareSpotifyTrackId() {
        TrackId id = TrackId.parseUntrusted("4uLU6hMCjMI75M1A2tKUQC");
        assertThat(id.value()).isEqualTo("spotify:track:4uLU6hMCjMI75M1A2tKUQC");
    }

    @Test
    void shouldParseSpotifyTrackUri() {
        TrackId id = TrackId.parseUntrusted("spotify:track:4uLU6hMCjMI75M1A2tKUQC");
        assertThat(id.value()).isEqualTo("spotify:track:4uLU6hMCjMI75M1A2tKUQC");
    }

    @Test
    void shouldRejectTrackUrls() {
        assertThatThrownBy(() -> TrackId.parseUntrusted("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("URL");
    }
}
