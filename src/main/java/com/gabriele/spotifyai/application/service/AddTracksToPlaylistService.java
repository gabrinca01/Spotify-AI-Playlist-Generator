package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.AddTracksToPlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;
import com.gabriele.spotifyai.application.dto.result.TrackSearchDiagnostic;
import com.gabriele.spotifyai.application.dto.result.TrackSearchOutcome;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.application.dto.result.UserPlaylistSummary;
import com.gabriele.spotifyai.application.port.in.AddTracksToPlaylistUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.SpotifyCredentialsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Appends searched tracks to an existing Spotify playlist.
 *
 * <p>Spotify HTTP is not wrapped in a database transaction — external I/O stays outside DB TX.
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
public class AddTracksToPlaylistService implements AddTracksToPlaylistUseCase {

    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;
    private final SpotifyCredentialsPort spotifyCredentialsPort;
    private final SpotifyClientPort spotifyClientPort;

    @Override
    public PlaylistGenerationResult addTracks(AddTracksToPlaylistCommand command) {
        if (command.playlistId() == null || command.playlistId().isBlank()) {
            throw new ValidationException("playlistId", "Playlist ID is required");
        }

        User user = loadCurrentUser();
        OAuthToken token = spotifyCredentialsPort.ensureValidToken(user);
        String playlistId = command.playlistId().trim();

        UserPlaylistSummary playlist = spotifyClientPort.getPlaylist(playlistId, token);
        log.info("Target playlist confirmed: id={} name='{}' trackCount={}",
                playlist.id(), playlist.name(), playlist.trackCount());

        List<Track> tracks = new ArrayList<>();
        List<TrackSearchDiagnostic> diagnostics = new ArrayList<>();

        for (String query : command.trackQueries()) {
            log.info("Resolving track to add to playlistId={} name='{}' query='{}'",
                    playlistId, playlist.name(), query.trim());
            TrackSearchOutcome outcome = spotifyClientPort.searchTracksWithDiagnostics(query.trim(), token);
            tracks.add(outcome.selected());
            diagnostics.add(toDiagnostic(outcome));
        }

        if (tracks.isEmpty()) {
            throw new ValidationException("trackQueries", "At least one track is required");
        }

        spotifyClientPort.addTracks(playlistId, tracks, token);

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
