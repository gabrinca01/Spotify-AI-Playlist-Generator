package com.gabriele.spotifyai.domain.service;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.shared.YearRange;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class IntentNormalizerTest {

    @Test
    void dedupesListsAndRecordsHardConstraints() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("90s Alt")
                .genres(List.of("Alternative Rock", "alternative rock"))
                .requiredArtists(List.of("Radiohead", " Radiohead "))
                .yearRange(new YearRange(1990, 1999))
                .maxTracks(25)
                .exactTrackCount(true)
                .avoidExplicit(true)
                .popularityPreference("less_mainstream")
                .build();

        PlaylistIntent normalized = IntentNormalizer.normalize(intent);

        assertThat(normalized.getGenres()).containsExactly("Alternative Rock");
        assertThat(normalized.getRequiredArtists()).containsExactly("Radiohead");
        assertThat(normalized.getHardConstraints())
                .anyMatch(item -> item.contains("exactly 25"))
                .anyMatch(item -> item.contains("1990-1999"))
                .anyMatch(item -> item.contains("Radiohead"));
        assertThat(normalized.getUnsupportedCriteria())
                .anyMatch(item -> item.toLowerCase().contains("popularity"));
    }
}
