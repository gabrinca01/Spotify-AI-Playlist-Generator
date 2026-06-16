package com.gabriele.spotifyai.domain.playlist;

import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.domain.user.UserId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link Playlist} aggregate root.
 *
 * <p>Testing philosophy: domain tests are pure — no Spring, no mocks.
 * They validate business invariants and state transitions.
 */
@DisplayName("Playlist Aggregate")
class PlaylistTest {

    @Test
    @DisplayName("shouldCreatePlaylistWhenIntentIsValid")
    void shouldCreatePlaylistWhenIntentIsValid() {
        // TODO: implement
        var intent = PlaylistIntent.builder()
                .title("Late 80s Rock")
                .genres(List.of("rock"))
                .yearRange(new YearRange(1987, 1989))
                .durationConstraint(DurationConstraint.ofHours(2))
                .maxTracks(50)
                .build();
        var tracks = List.of(
                Track.builder().id(TrackId.fromSpotifyUri("spotify:track:1"))
                        .name("Sweet Child O' Mine").artist("Guns N' Roses")
                        .durationMs(356000).releaseYear(1987).build());

        var playlist = Playlist.create(UserId.generate(), intent, tracks);

        assertThat(playlist.getName()).isEqualTo("Late 80s Rock");
        assertThat(playlist.getTracks()).hasSize(1);
    }

    @Test
    @DisplayName("shouldFailWhenIntentHasNoTitle")
    void shouldFailWhenIntentHasNoTitle() {
        var intent = PlaylistIntent.builder().title("").build();
        assertThatThrownBy(() -> Playlist.create(UserId.generate(), intent, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("shouldCalculateTotalDurationCorrectly")
    void shouldCalculateTotalDurationCorrectly() {
        // TODO: implement with multiple tracks
    }
}
