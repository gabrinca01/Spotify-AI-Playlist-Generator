package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.search.SearchDimension;
import com.gabriele.spotifyai.application.search.SearchPlan;
import com.gabriele.spotifyai.application.search.SearchPlanStep;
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

    @Test
    void shouldSearchEachGenreAndRequiredTrack() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Mix")
                .genres(List.of("alternative rock", "electronic"))
                .requiredTracks(List.of("Karma Police"))
                .yearRange(new YearRange(1990, 1999))
                .maxTracks(10)
                .build();

        var requests = PlaylistIntentSearchMapper.from(intent);

        assertThat(requests).anyMatch(request -> "Karma Police".equals(request.track()));
        assertThat(requests).anyMatch(request -> "alternative rock".equals(request.genre()));
        assertThat(requests).anyMatch(request -> "electronic".equals(request.genre()));
    }

    @Test
    void shouldPlanItalianAndInternationalDiscoveryWithoutInventingArtists() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Nostalgic Italian & International 2000s")
                .concept("nostalgic")
                .moods(List.of("nostalgic"))
                .languages(List.of("Italian", "English"))
                .excludedVersions(List.of("remix"))
                .yearRange(new YearRange(2000, 2009))
                .maxTracks(10)
                .originalPrompt("Create a nostalgic playlist with Italian and international music from the 2000s, avoiding remixes.")
                .hardConstraints(List.of("Italian and international music from the 2000s"))
                .build();

        SearchPlan plan = PlaylistIntentSearchMapper.plan(intent);

        assertThat(plan.mandatoryRequests()).noneMatch(request -> request.artist() != null);
        assertThat(plan.mandatorySteps()).extracting(SearchPlanStep::dimension)
                .contains(SearchDimension.LANGUAGE, SearchDimension.INTERNATIONAL);
        assertThat(plan.mandatoryRequests()).anyMatch(request ->
                request.keywords() != null && request.keywords().toLowerCase().contains("italian")
                        && Integer.valueOf(2000).equals(request.yearFrom())
                        && Integer.valueOf(2009).equals(request.yearTo()));
        assertThat(plan.mandatoryRequests()).anyMatch(request ->
                request.keywords() != null && request.keywords().toLowerCase().contains("international"));
    }

    @Test
    void shouldSearchRequiredAndPreferredArtistsSeparatelyFromGenreDiscovery() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("90s Alternative")
                .genres(List.of("alternative rock"))
                .requiredArtists(List.of("Radiohead"))
                .preferredArtists(List.of("Massive Attack"))
                .yearRange(new YearRange(1990, 1999))
                .maxTracks(10)
                .build();

        SearchPlan plan = PlaylistIntentSearchMapper.plan(intent);

        assertThat(plan.mandatorySteps())
                .anyMatch(step -> step.dimension() == SearchDimension.REQUIRED_ARTIST
                        && "Radiohead".equals(step.request().artist()));
        assertThat(plan.mandatorySteps())
                .anyMatch(step -> step.dimension() == SearchDimension.PREFERRED_ARTIST
                        && "Massive Attack".equals(step.request().artist()));
        assertThat(plan.mandatorySteps())
                .anyMatch(step -> step.dimension() == SearchDimension.GENRE
                        && "alternative rock".equals(step.request().genre()));
    }

    @Test
    void shouldNotSearchExcludedArtists() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("90s rock")
                .genres(List.of("alternative rock"))
                .preferredArtists(List.of("Radiohead"))
                .excludedArtists(List.of("Oasis"))
                .yearRange(new YearRange(1990, 1999))
                .maxTracks(10)
                .build();

        assertThat(PlaylistIntentSearchMapper.from(intent))
                .noneMatch(request -> "Oasis".equalsIgnoreCase(request.artist()));
    }

    @Test
    void shouldPlanBoundedBroadDiscoveryWithoutArtists() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Summer road trip")
                .concept("nostalgic summer road trip")
                .moods(List.of("nostalgic"))
                .maxTracks(10)
                .originalPrompt("Create a playlist for a nostalgic summer road trip.")
                .build();

        SearchPlan plan = PlaylistIntentSearchMapper.plan(intent);

        assertThat(plan.mandatoryRequests()).isNotEmpty();
        assertThat(plan.mandatoryRequests()).noneMatch(request -> request.artist() != null);
        assertThat(plan.mandatorySteps().getFirst().dimension()).isEqualTo(SearchDimension.BROAD_DISCOVERY);
    }
}
