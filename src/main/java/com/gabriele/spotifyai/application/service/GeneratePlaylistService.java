package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;
import com.gabriele.spotifyai.application.dto.result.TrackSearchDiagnostic;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.application.port.in.GeneratePlaylistUseCase;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyPlaylistCreator;
import com.gabriele.spotifyai.infrastructure.adapter.spotify.SpotifyTrackSearcher;
import com.gabriele.spotifyai.infrastructure.config.properties.AiProperties;
import com.gabriele.spotifyai.infrastructure.security.SpotifyOAuthService;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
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
 * First AI generation slice: extract artists + track count, search Spotify, create playlist.
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
@Transactional
public class GeneratePlaylistService implements GeneratePlaylistUseCase {

    /** Cap on Spotify candidates fetched per artist (aligned with intent maxTracks clamp). */
    private static final int MAX_CANDIDATES_PER_ARTIST = 30;

    private final AiClientPort aiClientPort;
    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;
    private final SpotifyOAuthService spotifyOAuthService;
    private final SpotifyTrackSearcher trackSearcher;
    private final SpotifyPlaylistCreator playlistCreator;
    private final PlaylistCompositionService playlistCompositionService;
    private final AiProperties aiProperties;

    @Override
    public PlaylistGenerationResult generate(GeneratePlaylistCommand command) {
        log.info("Generating playlist from prompt, correlationId={}", command.correlationId());

        User user = userRepositoryPort.findById(currentUserPort.getCurrentUserId())
                .orElseThrow(() -> new UnauthorizedException("User not found — please log in again"));
        OAuthToken token = spotifyOAuthService.ensureValidToken(user);

        PlaylistIntent intent = aiClientPort.extractIntent(command.prompt(), aiProperties.getPromptVersion());
        try {
            playlistCompositionService.validateIntentFeasibility(intent);
        } catch (IllegalArgumentException ex) {
            throw new ValidationException(ex.getMessage());
        }

        int candidatesPerArtist = candidatesPerArtist(intent);
        List<Track> candidates = new ArrayList<>();
        List<TrackSearchDiagnostic> diagnostics = new ArrayList<>();
        for (String artist : intent.getArtists()) {
            String query = "artist:\"" + artist + "\"";
            // Resolve Spotify artist id, then keep only tracks credited to that artist.
            // Request enough hits per artist to fill playlists larger than one /search page (10).
            List<Track> hits = trackSearcher.searchByArtist(artist, token, candidatesPerArtist);
            candidates.addAll(hits);
            diagnostics.add(TrackSearchDiagnostic.builder()
                    .inputQuery(artist)
                    .spotifyQuery(query)
                    .candidates(hits.stream().map(this::toSummary).toList())
                    .selected(hits.isEmpty() ? null : toSummary(hits.getFirst()))
                    .build());
            log.info("Artist search '{}': {} matching candidate(s) (wanted up to {})",
                    artist, hits.size(), candidatesPerArtist);
        }

        List<Track> selected = playlistCompositionService.selectRoundRobin(candidates, intent.getMaxTracks());
        if (selected.isEmpty()) {
            throw new ValidationException("artists", "No Spotify tracks found for the extracted artists");
        }
        if (selected.size() < intent.getMaxTracks()) {
            log.warn(
                    "Requested {} tracks but only found {}; creating playlist with available matches",
                    intent.getMaxTracks(), selected.size());
        }

        Playlist playlist = Playlist.builder()
                .ownerId(user.getId())
                .name(intent.getTitle())
                .description(intent.getDescription())
                .tracks(new ArrayList<>(selected))
                .createdAt(Instant.now())
                .build();

        Playlist created = playlistCreator.create(playlist, token);
        log.info("AI playlist created: id={} name='{}' requested={} selected={}",
                created.getId().value(), created.getName(), intent.getMaxTracks(), selected.size());

        return PlaylistGenerationResult.builder()
                .playlistId(created.getId().value())
                .playlistName(created.getName())
                .playlistUrl(created.getSpotifyUrl())
                .trackCount(created.getTracks().size())
                .status(GenerationStatus.COMPLETED)
                .tracks(created.getTracks().stream().map(this::toSummary).toList())
                .searchDiagnostics(diagnostics)
                .extractedTitle(intent.getTitle())
                .extractedArtists(intent.getArtists())
                .requestedTrackCount(intent.getMaxTracks())
                .completedAt(Instant.now())
                .build();
    }

    /**
     * How many Spotify candidates to fetch per artist so round-robin can fill {@code maxTracks}.
     *
     * <p>Spotify {@code /search} returns at most 10 tracks per request; {@link SpotifyTrackSearcher}
     * paginates. We still ask for a fair share per artist (plus a small buffer for dedupe).
     */
    static int candidatesPerArtist(PlaylistIntent intent) {
        int artistCount = Math.max(1, intent.getArtists().size());
        int share = (int) Math.ceil((double) intent.getMaxTracks() / artistCount);
        return Math.min(MAX_CANDIDATES_PER_ARTIST, Math.max(share + 3, 10));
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
