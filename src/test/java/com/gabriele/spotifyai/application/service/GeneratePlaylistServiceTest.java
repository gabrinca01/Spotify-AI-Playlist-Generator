package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.port.out.AiCandidateSelectionPort;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.application.port.out.AiSelectionObservabilityPort;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.SpotifyCredentialsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.application.search.SearchExecutionSettings;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistId;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GeneratePlaylistService")
class GeneratePlaylistServiceTest {

    static final String ID_A = "4uLU6hMCjMI75M1A2tKUQC";
    static final String ID_B = "7ouMYWpwJ422jRcDASZB7P";
    static final String ID_C = "0VjIjW4GlUZAMYd2vXMi3b";
    static final String ID_X = "3n3Ppam7vgaVa1iaRUc9Lp";

    @Mock private AiClientPort aiClientPort;
    @Mock private AiCandidateSelectionPort aiCandidateSelectionPort;
    @Mock private AiSelectionObservabilityPort selectionObservability;
    @Mock private CurrentUserPort currentUserPort;
    @Mock private UserRepositoryPort userRepositoryPort;
    @Mock private SpotifyCredentialsPort spotifyCredentialsPort;
    @Mock private SpotifyClientPort spotifyClientPort;

    private final CandidateSelectionValidator candidateSelectionValidator = new CandidateSelectionValidator();
    private final PlaylistCompositionService playlistCompositionService = new PlaylistCompositionService();
    private GeneratePlaylistService generatePlaylistService;

    @BeforeEach
    void setUp() {
        generatePlaylistService = new GeneratePlaylistService(
                aiClientPort,
                aiCandidateSelectionPort,
                candidateSelectionValidator,
                currentUserPort,
                userRepositoryPort,
                spotifyCredentialsPort,
                spotifyClientPort,
                playlistCompositionService,
                new MandatorySearchService(
                        spotifyClientPort, playlistCompositionService, SearchExecutionSettings.defaults()),
                selectionObservability);
    }

    @Test
    @DisplayName("uses AI selection then creates playlist after Java search")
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

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("Make 2 songs by Michael Jackson and Queen")).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token))).thenAnswer(invocation -> {
            TrackSearchCriteria criteria = invocation.getArgument(0);
            if ("Michael Jackson".equals(criteria.artist())) {
                return List.of(mj);
            }
            if ("Queen".equals(criteria.artist())) {
                return List.of(queen);
            }
            return List.of();
        });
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
        assertThat(result.searchDiagnostics()).hasSize(2);
        verify(aiCandidateSelectionPort).proposeSelection(any(), eq(intent), anyList(), eq(2), eq("corr-1"));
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

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("rock")).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token))).thenReturn(List.of(a, b));
        when(aiCandidateSelectionPort.proposeSelection(any(), any(), anyList(), anyInt(), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A, ID_X, ID_A)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token))).thenAnswer(inv -> createdFrom(inv.getArgument(0), userId));

        generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("rock")
                .correlationId("corr-unknown")
                .build());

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

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("Queen songs")).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token))).thenReturn(List.of(queen));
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

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("mix")).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token))).thenReturn(List.of(a, b));
        when(aiCandidateSelectionPort.proposeSelection(any(), any(), anyList(), eq(1), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A, ID_B)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token))).thenAnswer(inv -> createdFrom(inv.getArgument(0), userId));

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
    @DisplayName("fails closed when intent needs clarification")
    void shouldAskForClarificationInsteadOfGuessing() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Need clarification")
                .clarificationNeeded(true)
                .clarificationQuestion("Which band should I use?")
                .build();

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("Something like my favorite band")).thenReturn(intent);

        assertThatThrownBy(() -> generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("Something like my favorite band")
                .correlationId("corr-clarify")
                .build()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Which band should I use?");
        verify(spotifyClientPort, never()).searchTracks(any(TrackSearchCriteria.class), any());
    }

    @Test
    @DisplayName("does not silently relax an exact track count")
    void shouldRejectInsufficientTracksForExactCount() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Exact Mix")
                .genres(List.of("rock"))
                .maxTracks(2)
                .exactTrackCount(true)
                .build();
        Track only = track("spotify:track:" + ID_A, "Song A", "Artist");

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("exactly 2 rock songs")).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token))).thenReturn(List.of(only));
        when(aiCandidateSelectionPort.proposeSelection(any(), any(), anyList(), anyInt(), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A)));

        assertThatThrownBy(() -> generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("exactly 2 rock songs")
                .correlationId("corr-exact")
                .build()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("exact track count");
        verify(spotifyClientPort, never()).createPlaylist(any(), any());
    }

    @Test
    @DisplayName("executes Italian and international discovery without an invented artist search")
    void shouldSearchIntentDimensionsForNostalgic2000sRequest() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Nostalgic Italian & International 2000s")
                .concept("nostalgic")
                .moods(List.of("nostalgic"))
                .languages(List.of("Italian", "English"))
                .excludedVersions(List.of("remix"))
                .yearRange(new YearRange(2000, 2009))
                .maxTracks(2)
                .originalPrompt("Create a nostalgic playlist with Italian and international music from the 2000s, avoiding remixes.")
                .hardConstraints(List.of("Italian and international music from the 2000s"))
                .build();
        Track italian = track("spotify:track:" + ID_A, "Canzone", "Italian Artist", 2003);
        Track international = track("spotify:track:" + ID_B, "International Hit", "Global Artist", 2005);
        Track remix = track("spotify:track:" + ID_C, "Canzone Remix", "Italian Artist", 2004);

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent(intent.getOriginalPrompt())).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token)))
                .thenReturn(List.of(italian, international, remix));
        when(aiCandidateSelectionPort.proposeSelection(any(), eq(intent), anyList(), eq(2), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A, ID_B)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token)))
                .thenAnswer(inv -> createdFrom(inv.getArgument(0), userId));

        var result = generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt(intent.getOriginalPrompt())
                .correlationId("corr-2000s")
                .build());

        ArgumentCaptor<TrackSearchCriteria> searchCaptor = ArgumentCaptor.forClass(TrackSearchCriteria.class);
        verify(spotifyClientPort, org.mockito.Mockito.atLeast(2)).searchTracks(searchCaptor.capture(), eq(token));
        assertThat(searchCaptor.getAllValues()).noneMatch(criteria ->
                criteria.artist() != null && criteria.artist().toLowerCase().contains("eros"));
        assertThat(searchCaptor.getAllValues()).anyMatch(criteria ->
                criteria.keywords() != null && criteria.keywords().toLowerCase().contains("italian"));
        assertThat(searchCaptor.getAllValues()).anyMatch(criteria ->
                criteria.keywords() != null && criteria.keywords().toLowerCase().contains("international"));
        assertThat(result.tracks()).extracting(summary -> summary.name()).doesNotContain("Canzone Remix");
        verify(spotifyClientPort).createPlaylist(any(Playlist.class), eq(token));
    }

    @Test
    @DisplayName("searches both explicit artists")
    void shouldSearchBothRequiredArtists() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Radiohead and Massive Attack")
                .requiredArtists(List.of("Radiohead", "Massive Attack"))
                .maxTracks(2)
                .build();
        Track radiohead = track("spotify:track:" + ID_A, "Karma Police", "Radiohead");
        Track massive = track("spotify:track:" + ID_B, "Teardrop", "Massive Attack");

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("Create a playlist with Radiohead and Massive Attack.")).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token))).thenAnswer(invocation -> {
            TrackSearchCriteria criteria = invocation.getArgument(0);
            if ("Radiohead".equals(criteria.artist())) {
                return List.of(radiohead);
            }
            if ("Massive Attack".equals(criteria.artist())) {
                return List.of(massive);
            }
            return List.of();
        });
        when(aiCandidateSelectionPort.proposeSelection(any(), eq(intent), anyList(), eq(2), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A, ID_B)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token)))
                .thenAnswer(inv -> createdFrom(inv.getArgument(0), userId));

        generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("Create a playlist with Radiohead and Massive Attack.")
                .correlationId("corr-artists")
                .build());

        ArgumentCaptor<TrackSearchCriteria> captor = ArgumentCaptor.forClass(TrackSearchCriteria.class);
        verify(spotifyClientPort, org.mockito.Mockito.atLeast(2)).searchTracks(captor.capture(), eq(token));
        assertThat(captor.getAllValues()).extracting(TrackSearchCriteria::artist)
                .contains("Radiohead", "Massive Attack");
    }

    @Test
    @DisplayName("does not fail when a preferred artist is absent from results")
    void shouldTreatPreferredArtistsAsOptionalDuringComposition() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("90s alternative")
                .genres(List.of("alternative rock"))
                .preferredArtists(List.of("Radiohead"))
                .yearRange(new YearRange(1990, 1999))
                .maxTracks(1)
                .build();
        Track other = track("spotify:track:" + ID_A, "1979", "The Smashing Pumpkins", 1995);

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("90s alternative rock inspired by Radiohead")).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token))).thenAnswer(invocation -> {
            TrackSearchCriteria criteria = invocation.getArgument(0);
            if ("Radiohead".equals(criteria.artist())) {
                return List.of();
            }
            return List.of(other);
        });
        when(aiCandidateSelectionPort.proposeSelection(any(), eq(intent), anyList(), eq(1), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_A)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token)))
                .thenAnswer(inv -> createdFrom(inv.getArgument(0), userId));

        var result = generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("90s alternative rock inspired by Radiohead")
                .correlationId("corr-preferred")
                .build());

        assertThat(result.trackCount()).isEqualTo(1);
        ArgumentCaptor<TrackSearchCriteria> captor = ArgumentCaptor.forClass(TrackSearchCriteria.class);
        verify(spotifyClientPort, org.mockito.Mockito.atLeast(2)).searchTracks(captor.capture(), eq(token));
        assertThat(captor.getAllValues()).anyMatch(criteria -> "Radiohead".equals(criteria.artist()));
        assertThat(captor.getAllValues()).anyMatch(criteria -> "alternative rock".equals(criteria.genre()));
    }

    @Test
    @DisplayName("drops excluded artists after search")
    void shouldNotSelectExcludedArtists() {
        UserId userId = UserId.generate();
        User user = user(userId);
        OAuthToken token = token();
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("90s alternative")
                .genres(List.of("alternative rock"))
                .excludedArtists(List.of("Oasis"))
                .yearRange(new YearRange(1990, 1999))
                .maxTracks(1)
                .build();
        Track oasis = track("spotify:track:" + ID_A, "Wonderwall", "Oasis", 1995);
        Track keep = track("spotify:track:" + ID_B, "Karma Police", "Radiohead", 1997);

        stubUser(userId, user, token);
        when(aiClientPort.extractIntent("90s alternative rock excluding Oasis")).thenReturn(intent);
        when(spotifyClientPort.searchTracks(any(TrackSearchCriteria.class), eq(token)))
                .thenReturn(List.of(oasis, keep));
        when(aiCandidateSelectionPort.proposeSelection(any(), eq(intent), anyList(), eq(1), any()))
                .thenReturn(new AiTrackSelectionProposal(List.of(ID_B)));
        when(spotifyClientPort.createPlaylist(any(Playlist.class), eq(token)))
                .thenAnswer(inv -> createdFrom(inv.getArgument(0), userId));

        generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("90s alternative rock excluding Oasis")
                .correlationId("corr-exclude")
                .build());

        ArgumentCaptor<Playlist> captor = ArgumentCaptor.forClass(Playlist.class);
        verify(spotifyClientPort).createPlaylist(captor.capture(), eq(token));
        assertThat(captor.getValue().getTracks()).extracting(Track::getArtist).containsExactly("Radiohead");
        verify(aiCandidateSelectionPort).proposeSelection(any(), eq(intent), anyList(), eq(1), any());
    }

    @Test
    @DisplayName("does not depend on infrastructure adapter types")
    void shouldNotDependOnInfrastructureImplementations() {
        for (Field field : GeneratePlaylistService.class.getDeclaredFields()) {
            String typeName = field.getType().getName();
            assertThat(typeName)
                    .as(field.getName())
                    .doesNotStartWith("com.gabriele.spotifyai.infrastructure");
            assertThat(typeName).doesNotContain("AiPlannerPort");
        }
    }

    private void stubUser(UserId userId, User user, OAuthToken token) {
        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));
        when(spotifyCredentialsPort.ensureValidToken(user)).thenReturn(token);
    }

    private static Playlist createdFrom(Playlist requested, UserId userId) {
        return Playlist.builder()
                .id(PlaylistId.fromSpotifyId("pl1"))
                .ownerId(userId)
                .name(requested.getName())
                .tracks(new ArrayList<>(requested.getTracks()))
                .createdAt(Instant.now())
                .build();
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
        return track(uri, name, artist, 2001);
    }

    private static Track track(String uri, String name, String artist, int year) {
        return Track.builder()
                .id(TrackId.fromSpotifyUri(uri))
                .name(name)
                .artist(artist)
                .durationMs(294000)
                .releaseYear(year)
                .build();
    }
}
