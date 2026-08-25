package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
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
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyPlaylistCreator;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyTrackSearcher;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.security.SpotifyOAuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("GeneratePlaylistService")
class GeneratePlaylistServiceTest {

    @Mock private AiClientPort aiClientPort;
    @Mock private CurrentUserPort currentUserPort;
    @Mock private UserRepositoryPort userRepositoryPort;
    @Mock private SpotifyOAuthService spotifyOAuthService;
    @Mock private SpotifyTrackSearcher trackSearcher;
    @Mock private SpotifyPlaylistCreator playlistCreator;
    @Spy private PlaylistCompositionService playlistCompositionService = new PlaylistCompositionService();
    @Mock private AiProperties aiProperties;

    @InjectMocks
    private GeneratePlaylistService generatePlaylistService;

    @Test
    @DisplayName("creates a playlist from extracted artists and track count")
    void shouldCreatePlaylistWhenIntentIsValid() {
        UserId userId = UserId.generate();
        User user = User.builder()
                .id(userId)
                .spotifyUserId("spotify-user")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        OAuthToken token = new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer");
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("MJ & Queen Mix")
                .artists(List.of("Michael Jackson", "Queen"))
                .maxTracks(2)
                .build();
        Track mj = Track.builder()
                .id(TrackId.fromSpotifyUri("spotify:track:mj"))
                .name("Billie Jean")
                .artist("Michael Jackson")
                .durationMs(294000)
                .build();
        Track queen = Track.builder()
                .id(TrackId.fromSpotifyUri("spotify:track:queen"))
                .name("Bohemian Rhapsody")
                .artist("Queen")
                .durationMs(354000)
                .build();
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
        when(spotifyOAuthService.ensureValidToken(user)).thenReturn(token);
        when(aiProperties.getPromptVersion()).thenReturn("v1");
        when(aiClientPort.extractIntent("Make 2 songs by Michael Jackson and Queen", "v1"))
                .thenReturn(intent);
        when(trackSearcher.searchByArtist(eq("Michael Jackson"), eq(token), eq(10)))
                .thenReturn(List.of(mj));
        when(trackSearcher.searchByArtist(eq("Queen"), eq(token), eq(10)))
                .thenReturn(List.of(queen));
        when(playlistCreator.create(any(Playlist.class), eq(token))).thenReturn(created);

        var result = generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("Make 2 songs by Michael Jackson and Queen")
                .correlationId("corr-1")
                .build());

        assertThat(result.playlistId()).isEqualTo("pl1");
        assertThat(result.extractedArtists()).containsExactly("Michael Jackson", "Queen");
        assertThat(result.requestedTrackCount()).isEqualTo(2);
        assertThat(result.trackCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("requests enough Spotify candidates when maxTracks exceeds one search page")
    void shouldFetchMoreCandidatesWhenRequestingMoreThanTenTracks() {
        UserId userId = UserId.generate();
        User user = User.builder()
                .id(userId)
                .spotifyUserId("spotify-user")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        OAuthToken token = new OAuthToken("access", "refresh", Instant.now().plusSeconds(3600), "Bearer");
        PlaylistIntent intent = PlaylistIntent.builder()
                .title("Big MJ & Queen Mix")
                .artists(List.of("Michael Jackson", "Queen"))
                .maxTracks(24)
                .build();

        List<Track> mjTracks = new java.util.ArrayList<>();
        List<Track> queenTracks = new java.util.ArrayList<>();
        for (int i = 0; i < 15; i++) {
            mjTracks.add(Track.builder()
                    .id(TrackId.fromSpotifyUri("spotify:track:mj" + i))
                    .name("MJ " + i)
                    .artist("Michael Jackson")
                    .durationMs(200000)
                    .build());
            queenTracks.add(Track.builder()
                    .id(TrackId.fromSpotifyUri("spotify:track:q" + i))
                    .name("Queen " + i)
                    .artist("Queen")
                    .durationMs(200000)
                    .build());
        }
        List<Track> selected = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) {
            selected.add(mjTracks.get(i));
            selected.add(queenTracks.get(i));
        }
        Playlist created = Playlist.builder()
                .id(PlaylistId.fromSpotifyId("pl24"))
                .ownerId(userId)
                .name("Big MJ & Queen Mix")
                .spotifyUrl("https://open.spotify.com/playlist/pl24")
                .tracks(selected)
                .createdAt(Instant.now())
                .build();

        // 24 tracks / 2 artists => share 12 + buffer 3 => 15 candidates each
        assertThat(GeneratePlaylistService.candidatesPerArtist(intent)).isEqualTo(15);

        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(user));
        when(spotifyOAuthService.ensureValidToken(user)).thenReturn(token);
        when(aiProperties.getPromptVersion()).thenReturn("v1");
        when(aiClientPort.extractIntent("Make 24 songs by Michael Jackson and Queen", "v1"))
                .thenReturn(intent);
        when(trackSearcher.searchByArtist(eq("Michael Jackson"), eq(token), eq(15)))
                .thenReturn(mjTracks);
        when(trackSearcher.searchByArtist(eq("Queen"), eq(token), eq(15)))
                .thenReturn(queenTracks);
        when(playlistCreator.create(any(Playlist.class), eq(token))).thenReturn(created);

        var result = generatePlaylistService.generate(GeneratePlaylistCommand.builder()
                .userId(userId.value().value().toString())
                .prompt("Make 24 songs by Michael Jackson and Queen")
                .correlationId("corr-24")
                .build());

        assertThat(result.requestedTrackCount()).isEqualTo(24);
        assertThat(result.trackCount()).isEqualTo(24);
    }
}
