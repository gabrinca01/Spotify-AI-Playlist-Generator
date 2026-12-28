package com.gabriele.spotifyai.domain.playlist;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlaylistIntentV2Test {

    @Test
    void unionsRequiredAndPreferredArtists() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Mix")
                .requiredArtists(List.of("Radiohead"))
                .preferredArtists(List.of("The Smile"))
                .artists(List.of("Radiohead"))
                .build();

        assertThat(intent.getArtists()).containsExactly("Radiohead", "The Smile");
    }

    @Test
    void rejectsConflictingArtistInclusionAndExclusion() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Mix")
                .requiredArtists(List.of("Queen"))
                .excludedArtists(List.of("queen"))
                .build();

        assertThatThrownBy(intent::validate)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Conflicting");
    }

    @Test
    void allowsClarificationWithoutSearchCriteria() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Need a band name")
                .clarificationNeeded(true)
                .clarificationQuestion("Which band should I use?")
                .build();

        intent.validate();
        assertThat(intent.isClarificationNeeded()).isTrue();
    }

    @Test
    void exactCountWhenMinEqualsMax() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Mix")
                .genres(List.of("rock"))
                .maxTracks(12)
                .minTracks(12)
                .build();

        assertThat(intent.requiresExactTrackCount()).isTrue();
    }
}
