package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.CreatePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;
import com.gabriele.spotifyai.application.dto.result.TrackSearchDiagnostic;
import com.gabriele.spotifyai.application.dto.result.TrackSearchOutcome;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.application.port.in.CreatePlaylistUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.SpotifyCredentialsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import com.gabriele.spotifyai.domain.playlist.Playlist;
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
 * Creates a Spotify playlist by searching for tracks and calling the Web API.
 *
 * <p>Spotify HTTP is not wrapped in a database transaction — external I/O stays outside DB TX.
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
public class CreatePlaylistService implements CreatePlaylistUseCase {

    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;
    private final SpotifyCredentialsPort spotifyCredentialsPort;
    private final SpotifyClientPort spotifyClientPort;

    @Override
    public PlaylistGenerationResult create(CreatePlaylistCommand command) {
        User user = loadCurrentUser();
        OAuthToken token = spotifyCredentialsPort.ensureValidToken(user);

        List<Track> tracks = new ArrayList<>();
        List<TrackSearchDiagnostic> diagnostics = new ArrayList<>();

        for (String query : command.trackQueries()) {
            log.info("Resolving track for playlist='{}' query='{}'", command.name(), query.trim());
            TrackSearchOutcome outcome = spotifyClientPort.searchTracksWithDiagnostics(query.trim(), token);
            tracks.add(outcome.selected());
            diagnostics.add(toDiagnostic(outcome));
        }

        if (tracks.isEmpty()) {
            throw new ValidationException("trackQueries", "At least one track is required");
        }

        Playlist playlist = Playlist.builder()
                .ownerId(user.getId())
                .name(command.name())
                .description(command.description())
                .tracks(new ArrayList<>(tracks))
                .createdAt(Instant.now())
                .build();

        Playlist created = spotifyClientPort.createPlaylist(playlist, token);

        log.info("Playlist created for user={} playlistId={} trackCount={}",
                user.getId(), created.getId().value(), created.getTracks().size());

        return PlaylistGenerationResult.builder()
                .playlistId(created.getId().value())
                .playlistName(created.getName())
                .playlistUrl(created.getSpotifyUrl())
                .trackCount(created.getTracks().size())
                .status(GenerationStatus.COMPLETED)
                .tracks(created.getTracks().stream().map(this::toSummary).toList())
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
