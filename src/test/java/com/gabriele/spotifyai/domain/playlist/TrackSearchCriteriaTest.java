package com.gabriele.spotifyai.domain.playlist;

import com.gabriele.spotifyai.domain.shared.YearRange;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("TrackSearchCriteria")
class TrackSearchCriteriaTest {

    @Test
    void shouldRejectInvalidTrackLimitAboveCapByClamping() {
        TrackSearchCriteria criteria = new TrackSearchCriteria("Queen", null, null, null, null, null, 99);
        assertThat(criteria.limit()).isEqualTo(TrackSearchCriteria.MAX_LIMIT);
    }

    @Test
    void shouldRejectUrlInArtistField() {
        assertThatThrownBy(() -> new TrackSearchCriteria(
                "https://api.spotify.com/v1/search?q=queen", null, null, null, null, null, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("URL");
    }

    @Test
    void shouldRequireAtLeastOneCriterion() {
        assertThatThrownBy(() -> new TrackSearchCriteria(null, null, null, null, null, null, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("criterion");
    }

    @Test
    void shouldAcceptGenreAndYear() {
        TrackSearchCriteria criteria = new TrackSearchCriteria(
                null, null, null, "rock", null, new YearRange(1980, 1989), 20);
        assertThat(criteria.genre()).isEqualTo("rock");
        assertThat(criteria.yearRange().startYear()).isEqualTo(1980);
        assertThat(criteria.limit()).isEqualTo(20);
    }

    @Test
    void shouldAcceptMoodKeywords() {
        TrackSearchCriteria criteria = new TrackSearchCriteria(
                null, null, null, null, "melancholic atmospheric", null, 10);
        assertThat(criteria.keywords()).isEqualTo("melancholic atmospheric");
    }
}
