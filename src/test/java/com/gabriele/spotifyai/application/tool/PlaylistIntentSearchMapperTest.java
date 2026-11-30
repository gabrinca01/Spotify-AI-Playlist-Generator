package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.shared.YearRange;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlaylistIntentSearchMapperTest {

    @Test
    void shouldEmitOneSearchPerArtist() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("MJ & Queen Mix")
                .artists(List.of("Michael Jackson", "Queen"))
                .maxTracks(24)
                .build();

        var requests = PlaylistIntentSearchMapper.from(intent);

        assertThat(requests).hasSize(2);
        assertThat(requests.get(0).artist()).isEqualTo("Michael Jackson");
        assertThat(requests.get(1).artist()).isEqualTo("Queen");
        assertThat(requests.get(0).limit()).isEqualTo(15);
    }

    @Test
    void shouldSearchGenreAndYearWhenNoArtists() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("80s Rock")
                .genres(List.of("rock"))
                .yearRange(new YearRange(1980, 1989))
                .maxTracks(20)
                .build();

        var requests = PlaylistIntentSearchMapper.from(intent);

        assertThat(requests).hasSize(1);
        assertThat(requests.getFirst().genre()).isEqualTo("rock");
        assertThat(requests.getFirst().yearFrom()).isEqualTo(1980);
        assertThat(requests.getFirst().yearTo()).isEqualTo(1989);
        assertThat(requests.getFirst().limit()).isEqualTo(20);
    }
}
