package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.AddTracksToPlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;
import com.gabriele.spotifyai.application.dto.result.TrackSearchDiagnostic;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.application.port.in.AddTracksToPlaylistUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyPlaylistItemService;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyTrackSearcher;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyUserPlaylistService;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.TrackSearchOutcome;
import com.gabriele.spotifyai.infrastructure.security.SpotifyOAuthService;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Appends searched tracks to an existing Spotify playlist.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AddTracksToPlaylistService implements AddTracksToPlaylistUseCase {

    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;
    private final SpotifyOAuthService spotifyOAuthService;
    private final SpotifyTrackSearcher trackSearcher;
    private final SpotifyPlaylistItemService playlistItemService;
    private final SpotifyUserPlaylistService spotifyUserPlaylistService;

    @Override
    @Transactional
    public PlaylistGenerationResult addTracks(AddTracksToPlaylistCommand command) {
        if (command.playlistId() == null || command.playlistId().isBlank()) {
            throw new ValidationException("playlistId", "Playlist ID is required");
        }

        User user = loadCurrentUser();
        OAuthToken token = spotifyOAuthService.ensureValidToken(user);
        String playlistId = command.playlistId().trim();

        UserPlaylistSummary playlist = spotifyUserPlaylistService.getPlaylist(playlistId, token);
        log.info("Target playlist confirmed: id={} name='{}' trackCount={}",
                playlist.id(), playlist.name(), playlist.trackCount());

        List<Track> tracks = new ArrayList<>();
        List<TrackSearchDiagnostic> diagnostics = new ArrayList<>();

        for (String query : command.trackQueries()) {
            log.info("Resolving track to add to playlistId={} name='{}' query='{}'",
                    playlistId, playlist.name(), query.trim());
            TrackSearchOutcome outcome = trackSearcher.searchWithDiagnostics(query.trim(), token);
            tracks.add(outcome.selected());
            diagnostics.add(toDiagnostic(outcome));
        }

        if (tracks.isEmpty()) {
            throw new ValidationException("trackQueries", "At least one track is required");
        }

        playlistItemService.addItems(playlistId, tracks, token);

        log.info("Added {} track(s) to playlistId={} name='{}' for user={}",
                tracks.size(), playlistId, playlist.name(), user.getId());

        return PlaylistGenerationResult.builder()
                .playlistId(playlistId)
                .playlistName(playlist.name())
                .playlistUrl(playlist.spotifyUrl())
                .trackCount(tracks.size())
                .status(GenerationStatus.COMPLETED)
                .tracks(tracks.stream().map(this::toSummary).toList())
                .searchDiagnostics(diagnostics)
                .completedAt(Instant.now())
                .build();
    }

    private User loadCurrentUser() {
        return userRepositoryPort.findById(currentUserPort.getCurrentUserId())
                .orElseThrow(() -> new UnauthorizedException("User not found — please log in again"));
    }

    private TrackSearchDiagnostic toDiagnostic(TrackSearchOutcome outcome) {
        return TrackSearchDiagnostic.builder()
                .inputQuery(outcome.inputQuery())
                .spotifyQuery(outcome.spotifyQuery())
                .candidates(outcome.candidates().stream().map(this::toSummary).toList())
                .selected(toSummary(outcome.selected()))
                .build();
    }

    private TrackSummary toSummary(Track track) {
        return TrackSummary.builder()
                .id(track.getId().value())
                .name(track.getName())
                .artist(track.getArtist())
                .album(track.getAlbum())
                .durationMs(track.getDurationMs())
                .build();
    }
}
