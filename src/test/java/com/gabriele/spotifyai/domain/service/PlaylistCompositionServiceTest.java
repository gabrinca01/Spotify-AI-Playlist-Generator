package com.gabriele.spotifyai.domain.service;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.domain.shared.YearRange;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlaylistCompositionServiceTest {

    private final PlaylistCompositionService service = new PlaylistCompositionService();

    @Test
    void hardFiltersDropExplicitExcludedAndLongTracks() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Clean")
                .genres(List.of("rock"))
                .avoidExplicit(true)
                .excludedArtists(List.of("Drake"))
                .maxTrackDurationMinutes(6)
                .yearRange(new YearRange(1990, 1999))
                .build();

        Track keep = track("spotify:track:aaaaaaaaaaaaaaaaaaaaaa", "Karma Police", "Radiohead", 1997, 280000, false);
        Track explicit = track("spotify:track:bbbbbbbbbbbbbbbbbbbbbb", "Explicit Song", "Radiohead", 1997, 200000, true);
        Track excluded = track("spotify:track:cccccccccccccccccccccc", "Hit", "Drake", 1997, 200000, false);
        Track tooLong = track("spotify:track:dddddddddddddddddddddd", "Epic", "Radiohead", 1997, 400000, false);
        Track wrongYear = track("spotify:track:eeeeeeeeeeeeeeeeeeeeee", "Old", "Radiohead", 1985, 200000, false);

        assertThat(service.applyHardFilters(List.of(keep, explicit, excluded, tooLong, wrongYear), intent))
                .containsExactly(keep);
    }

    @Test
    void roundRobinRespectsPerArtistCap() {
        List<Track> candidates = List.of(
                track("spotify:track:aaaaaaaaaaaaaaaaaaaaaa", "A1", "Queen", 1980, 200000, false),
                track("spotify:track:bbbbbbbbbbbbbbbbbbbbbb", "A2", "Queen", 1981, 200000, false),
                track("spotify:track:cccccccccccccccccccccc", "B1", "Bowie", 1980, 200000, false));

        List<Track> selected = service.selectRoundRobin(candidates, 3, 1);

        assertThat(selected).hasSize(2);
        assertThat(selected).extracting(Track::getArtist).containsExactly("Queen", "Bowie");
    }

    @Test
    void sequencingMovesStartAndEndAndSpreadsArtists() {
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Seq")
                .artists(List.of("Queen", "Bowie"))
                .avoidConsecutiveSameArtist(true)
                .startWith("Under Pressure")
                .endWith("Heroes")
                .build();
        Track queen1 = track("spotify:track:aaaaaaaaaaaaaaaaaaaaaa", "Bohemian Rhapsody", "Queen", 1975, 200000, false);
        Track queen2 = track("spotify:track:bbbbbbbbbbbbbbbbbbbbbb", "Under Pressure", "Queen", 1981, 200000, false);
        Track bowie = track("spotify:track:cccccccccccccccccccccc", "Heroes", "David Bowie", 1977, 200000, false);

        List<Track> ordered = service.applySequencing(List.of(queen1, queen2, bowie), intent);

        assertThat(ordered.getFirst().getName()).isEqualTo("Under Pressure");
        assertThat(ordered.getLast().getName()).isEqualTo("Heroes");
    }

    private static Track track(
            String uri, String name, String artist, int year, int durationMs, boolean explicit) {
        return Track.builder()
                .id(TrackId.fromSpotifyUri(uri))
                .name(name)
                .artist(artist)
                .album("Album")
                .durationMs(durationMs)
                .releaseYear(year)
                .explicit(explicit)
                .build();
    }
}
