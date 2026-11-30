package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.dto.result.CandidateSelectionResult;
import com.gabriele.spotifyai.application.dto.tool.CandidateTrackView;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CandidateSelectionValidator")
class CandidateSelectionValidatorTest {

    static final String ID_A = "4uLU6hMCjMI75M1A2tKUQC";
    static final String ID_B = "7ouMYWpwJ422jRcDASZB7P";
    static final String ID_C = "11dFghVXANMlKmJYs3CQ8X";
    static final String ID_X = "0VjIjW4GlUZAMYd2vXMi3b";

    private CandidateSelectionValidator validator;

    @BeforeEach
    void setUp() {
        validator = new CandidateSelectionValidator();
    }

    @Test
    void shouldSelectOnlyProvidedCandidates() {
        List<Track> candidates = List.of(track(ID_A), track(ID_B), track(ID_C));
        CandidateSelectionResult result = validator.validate(
                new AiTrackSelectionProposal(List.of(
                        "spotify:track:" + ID_A,
                        ID_C)),
                candidates,
                10);

        assertThat(result.selectedTracks()).extracting(t -> t.getId().value())
                .containsExactly("spotify:track:" + ID_A, "spotify:track:" + ID_C);
        assertThat(result.rejectedUnknownCount()).isZero();
    }

    @Test
    void shouldRespectRequestedTrackCount() {
        List<Track> candidates = List.of(track(ID_A), track(ID_B), track(ID_C));
        CandidateSelectionResult result = validator.validate(
                new AiTrackSelectionProposal(List.of(ID_A, ID_B, ID_C)),
                candidates,
                2);

        assertThat(result.selectedTracks()).hasSize(2);
        assertThat(result.truncatedCount()).isEqualTo(1);
        assertThat(result.acceptedCount()).isEqualTo(2);
    }

    @Test
    void shouldRemoveDuplicateSelections() {
        List<Track> candidates = List.of(track(ID_A), track(ID_B));
        CandidateSelectionResult result = validator.validate(
                new AiTrackSelectionProposal(List.of(ID_A, ID_A, "spotify:track:" + ID_A, ID_B)),
                candidates,
                10);

        assertThat(result.selectedTracks()).hasSize(2);
        assertThat(result.duplicateCount()).isEqualTo(2);
    }

    @Test
    void shouldRejectUnknownTrackIds() {
        List<Track> candidates = List.of(track(ID_A), track(ID_B));
        CandidateSelectionResult result = validator.validate(
                new AiTrackSelectionProposal(List.of(ID_A, ID_X, "https://open.spotify.com/track/" + ID_B)),
                candidates,
                10);

        assertThat(result.selectedTracks()).extracting(t -> t.getId().value())
                .containsExactly("spotify:track:" + ID_A);
        assertThat(result.rejectedUnknownCount()).isEqualTo(2);
    }

    @Test
    void shouldHandleEmptyCandidateList() {
        CandidateSelectionResult result = validator.validate(
                new AiTrackSelectionProposal(List.of(ID_A)),
                List.of(),
                5);

        assertThat(result.isEmpty()).isTrue();
        assertThat(result.rejectedUnknownCount()).isEqualTo(1);
    }

    @Test
    void shouldHandleMalformedAiResponse() {
        List<Track> candidates = List.of(track(ID_A));
        CandidateSelectionResult result = validator.validate(
                new AiTrackSelectionProposal(null),
                candidates,
                5);

        assertThat(result.isEmpty()).isTrue();
        assertThat(result.proposedIdCount()).isZero();
    }

    @Test
    void shouldCapCandidatesPresentedToAi() {
        List<Track> candidates = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            String id = String.format("aaaaaaaaaaaaaaaaaa%02d", i); // 22 chars
            candidates.add(track(id));
        }

        List<CandidateTrackView> views = validator.toViews(candidates);
        assertThat(views).hasSize(CandidateSelectionValidator.MAX_CANDIDATES_PRESENTED);
    }

    private static Track track(String id) {
        return Track.builder()
                .id(TrackId.fromSpotifyUri("spotify:track:" + id))
                .name("Song " + id.substring(0, 4))
                .artist("Artist")
                .album("Album")
                .durationMs(200_000)
                .releaseYear(1985)
                .build();
    }
}
