package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.dto.result.PlaylistPlanningResult;
import com.gabriele.spotifyai.application.port.out.AiCandidateSelectionPort;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.application.port.out.AiPlannerPort;
import com.gabriele.spotifyai.application.port.out.AiSelectionObservabilityPort;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.SpotifyCredentialsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GeneratePlaylistService")
class GeneratePlaylistServiceTest {

    static final String ID_A = "4uLU6hMCjMI75M1A2tKUQC";
    static final String ID_B = "7ouMYWpwJ422jRcDASZB7P";
    static final String ID_X = "0VjIjW4GlUZAMYd2vXMi3b";

    @Mock private AiClientPort aiClientPort;
    @Mock private AiPlannerPort aiPlannerPort;
    @Mock private AiCandidateSelectionPort aiCandidateSelectionPort;
    @Mock private AiSelectionObservabilityPort selectionObservability;
    @Mock private CurrentUserPort currentUserPort;
    @Mock private UserRepositoryPort userRepositoryPort;
    @Mock private SpotifyCredentialsPort spotifyCredentialsPort;
    @Mock private SpotifyClientPort spotifyClientPort;
    @Spy private CandidateSelectionValidator candidateSelectionValidator = new CandidateSelectionValidator();
    @Spy private PlaylistCompositionService playlistCompositionService = new PlaylistCompositionService();

    @InjectMocks
    private GeneratePlaylistService generatePlaylistService;

    @Test
    @DisplayName("uses AI selection then creates playlist when planner only searches")
    void shouldSelectCandidatesWithAiThenCreatePlaylist() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = intent("MJ & Queen Mix", List.of("Michael Jackson", "Queen"), 2);
        Track mj = track("spotify:track:" + ID_A, "Billie Jean", "Michael Jackson");
        Track queen = track("spotify:track:" + ID_B, "Bohemian Rhapsody", "Queen");
        Playlist created = Playlist.builder()
                .id(PlaylistId.fromSpotifyId("pl1"))
                .ownerId(userId)
                .name("MJ & Queen Mix")
                .spotifyUrl("https://open.spotify.com/playlist/pl1")
                .tracks(List.of(mj, queen))
                .createdAt(Instant.now())
                .build();

        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));
        when(spotifyCredentialsPort.ensureValidToken(user)).thenReturn(token);
        doReturn(intent).when(aiClientPort).extractIntent("Make 2 songs by Michael Jackson and Queen");
        when(aiPlannerPort.planPlaylist(any(), eq(intent), eq(userId), eq(token), eq("corr-1")))
                .thenReturn(new PlaylistPlanningResult(null, List.of(mj, queen), List.of()));
        when(aiCandidateSelectionPort.proposeSelection(any(), eq(intent), anyList(), eq(2), eq("corr-1")))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A, ID_B)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token))).thenReturn(created);

        var result = generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("Make 2 songs by Michael Jackson and Queen")
                .correlationId("corr-1")
                .build());

        assertThat(result.playlistId()).isEqualTo("pl1");
        assertThat(result.trackCount()).isEqualTo(2);
        verify(aiCandidateSelectionPort).proposeSelection(any(), eq(intent), anyList(), eq(2), eq("corr-1"));
        verify(selectionObservability).recordAccepted(2);
        verify(spotifyClientPort).createPlaylist(any(Playlist.class), eq(token));
    }

    @Test
    @DisplayName("rejects unknown AI track ids and keeps only candidates")
    void shouldRejectUnknownTrackIdsFromAiSelection() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = intent("Rock", List.of(), 2);
        Track a = track("spotify:track:" + ID_A, "Song A", "Artist");
        Track b = track("spotify:track:" + ID_B, "Song B", "Artist");
        Playlist created = Playlist.builder()
                .id(PlaylistId.fromSpotifyId("pl1"))
                .ownerId(userId)
                .name("Rock")
                .tracks(List.of(a))
                .createdAt(Instant.now())
                .build();

        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));
        when(spotifyCredentialsPort.ensureValidToken(user)).thenReturn(token);
        doReturn(intent).when(aiClientPort).extractIntent("rock");
        when(aiPlannerPort.planPlaylist(any(), eq(intent), eq(userId), eq(token), any()))
                .thenReturn(new PlaylistPlanningResult(null, List.of(a, b), List.of()));
        when(aiCandidateSelectionPort.proposeSelection(any(), any(), anyList(), anyInt(), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A, ID_X, ID_A)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token))).thenAnswer(inv -> {
            Playlist requested = inv.getArgument(0);
            return Playlist.builder()
                    .id(PlaylistId.fromSpotifyId("pl1"))
                    .ownerId(userId)
                    .name(requested.getName())
                    .tracks(new ArrayList<>(requested.getTracks()))
                    .createdAt(Instant.now())
                    .build();
        });

        generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("rock")
                .correlationId("corr-unknown")
                .build());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Playlist> captor = ArgumentCaptor.forClass(Playlist.class);
        verify(spotifyClientPort).createPlaylist(captor.capture(), eq(token));
        assertThat(captor.getValue().getTracks()).hasSize(1);
        assertThat(captor.getValue().getTracks().getFirst().getId().value())
                .isEqualTo("spotify:track:" + ID_A);
        verify(selectionObservability).recordRejected(2);
    }

    @Test
    @DisplayName("falls back to round-robin when AI selection fails")
    void shouldFallbackWhenAiSelectionFails() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = intent("Queen Mix", List.of("Queen"), 1);
        Track queen = track("spotify:track:" + ID_A, "Bohemian Rhapsody", "Queen");
        Playlist created = Playlist.builder()
                .id(PlaylistId.fromSpotifyId("pl1"))
                .ownerId(userId)
                .name("Queen Mix")
                .tracks(List.of(queen))
                .createdAt(Instant.now())
                .build();

        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));
        when(spotifyCredentialsPort.ensureValidToken(user)).thenReturn(token);
        doReturn(intent).when(aiClientPort).extractIntent("Queen songs");
        when(aiPlannerPort.planPlaylist(any(), eq(intent), eq(userId), eq(token), any()))
                .thenReturn(new PlaylistPlanningResult(null, List.of(queen), List.of()));
        when(aiCandidateSelectionPort.proposeSelection(any(), any(), anyList(), anyInt(), any()))
                .thenThrow(new AiServiceException("model down"));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token))).thenReturn(created);

        var result = generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("Queen songs")
                .correlationId("corr-fb")
                .build());

        assertThat(result.playlistId()).isEqualTo("pl1");
        verify(selectionObservability).recordFallback();
        verify(spotifyClientPort).createPlaylist(any(Playlist.class), eq(token));
    }

    @Test
    @DisplayName("truncates AI selection that exceeds requested track count")
    void shouldEnforceRequestedTrackLimitOnAiSelection() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = intent("Mix", List.of(), 1);
        Track a = track("spotify:track:" + ID_A, "A", "Artist");
        Track b = track("spotify:track:" + ID_B, "B", "Artist");

        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));
        when(spotifyCredentialsPort.ensureValidToken(user)).thenReturn(token);
        doReturn(intent).when(aiClientPort).extractIntent("mix");
        when(aiPlannerPort.planPlaylist(any(), eq(intent), eq(userId), eq(token), any()))
                .thenReturn(new PlaylistPlanningResult(null, List.of(a, b), List.of()));
        when(aiCandidateSelectionPort.proposeSelection(any(), any(), anyList(), eq(1), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A, ID_B)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token))).thenAnswer(inv -> {
            Playlist requested = inv.getArgument(0);
            return Playlist.builder()
                    .id(PlaylistId.fromSpotifyId("pl1"))
                    .ownerId(userId)
                    .name("Mix")
                    .tracks(new ArrayList<>(requested.getTracks()))
                    .createdAt(Instant.now())
                    .build();
        });

        generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("mix")
                .correlationId("corr-trunc")
                .build());

        ArgumentCaptor<Playlist> captor = ArgumentCaptor.forClass(Playlist.class);
        verify(spotifyClientPort).createPlaylist(captor.capture(), eq(token));
        assertThat(captor.getValue().getTracks()).hasSize(1);
    }

    @Test
    @DisplayName("returns the tool-created playlist without a second Java create")
    void shouldReturnPlaylistCreatedByTools() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = intent("Best 80s Rock", List.of(), 2);
        Track track = track("spotify:track:" + ID_A, "Song", "Artist");
        Playlist toolCreated = Playlist.builder()
                .id(PlaylistId.fromSpotifyId("pl-tools"))
                .ownerId(userId)
                .name("Best 80s Rock")
                .spotifyUrl("https://open.spotify.com/playlist/pl-tools")
                .tracks(List.of(track))
                .createdAt(Instant.now())
                .build();

        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));
        when(spotifyCredentialsPort.ensureValidToken(user)).thenReturn(token);
        doReturn(intent).when(aiClientPort).extractIntent("80s rock");
        when(aiPlannerPort.planPlaylist(any(), eq(intent), eq(userId), eq(token), eq("corr-tools")))
                .thenReturn(new PlaylistPlanningResult(toolCreated, List.of(track), List.of()));

        var result = generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("80s rock")
                .correlationId("corr-tools")
                .build());

        assertThat(result.playlistId()).isEqualTo("pl-tools");
        verify(aiCandidateSelectionPort, never()).proposeSelection(any(), any(), anyList(), anyInt(), any());
        verify(spotifyClientPort, never()).createPlaylist(any(), any());
    }

    @Test
    @DisplayName("rejects a tool-created playlist that has no tracks")
    void shouldRejectToolCreatedPlaylistWithNoTracks() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = intent("Empty", List.of("Queen"), 1);
        Playlist empty = Playlist.builder()
                .id(PlaylistId.fromSpotifyId("pl-empty"))
                .ownerId(userId)
                .name("Empty")
                .tracks(new ArrayList<>())
                .createdAt(Instant.now())
                .build();

        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));
        when(spotifyCredentialsPort.ensureValidToken(user)).thenReturn(token);
        doReturn(intent).when(aiClientPort).extractIntent("empty");
        when(aiPlannerPort.planPlaylist(any(), eq(intent), eq(userId), eq(token), any()))
                .thenReturn(new PlaylistPlanningResult(empty, List.of(), List.of()));

        assertThatThrownBy(() -> generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("empty")
                .correlationId("corr-empty")
                .build()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("no tracks were added");
        verify(spotifyClientPort, never()).createPlaylist(any(), any());
    }

    @Test
    @DisplayName("does not depend on infrastructure adapter types")
    void shouldNotDependOnInfrastructureImplementations() {
        for (Field field : GeneratePlaylistService.class.getDeclaredFields()) {
            String typeName = field.getType().getName();
            assertThat(typeName)
                    .as(field.getName())
                    .doesNotStartWith("com.gabriele.spotifyai.infrastructure");
        }
    }

    private static User user(UserId userId) {
        return User.builder()
                .id(userId)
                .spotifyUserId("spotify-user")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    private static OAuthToken token() {
        return new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer");
    }

    private static PlaylistIntent intent(String title, List<String> artists, int maxTracks) {
        return PlaylistIntent.builder()
                .title(title)
                .artists(artists)
                .genres(artists.isEmpty() ? List.of("rock") : List.of())
                .maxTracks(maxTracks)
                .build();
    }

    private static Track track(String uri, String name, String artist) {
        return Track.builder()
                .id(TrackId.fromSpotifyUri(uri))
                .name(name)
                .artist(artist)
                .durationMs(294000)
                .build();
    }
}
