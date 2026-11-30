package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.dto.result.CandidateSelectionResult;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;
import com.gabriele.spotifyai.application.dto.result.PlaylistPlanningResult;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.application.dto.tool.CandidateTrackView;
import com.gabriele.spotifyai.application.port.in.GeneratePlaylistUseCase;
import com.gabriele.spotifyai.application.port.out.AiCandidateSelectionPort;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.application.port.out.AiPlannerPort;
import com.gabriele.spotifyai.application.port.out.AiSelectionObservabilityPort;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.SpotifyCredentialsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.domain.generation.GenerationStatus;
import com.gabriele.spotifyai.domain.playlist.Playlist;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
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
 * AI generation orchestration.
 *
 * <p>Preferred path when tools only searched:
 * candidates → AI selection → Java validation → create playlist.
 *
 * <p>If the planner already created and added via tools, that playlist is returned.
 * If AI selection fails or yields nothing, deterministic round-robin is used.
 *
 * <p>No {@code @Transactional}: AI and Spotify HTTP must not hold a database transaction.
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
public class GeneratePlaylistService implements GeneratePlaylistUseCase {

    private final AiClientPort aiClientPort;
    private final AiPlannerPort aiPlannerPort;
    private final AiCandidateSelectionPort aiCandidateSelectionPort;
    private final CandidateSelectionValidator candidateSelectionValidator;
    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;
    private final SpotifyCredentialsPort spotifyCredentialsPort;
    private final SpotifyClientPort spotifyClientPort;
    private final PlaylistCompositionService playlistCompositionService;
    private final AiSelectionObservabilityPort selectionObservability;

    @Override
    public PlaylistGenerationResult generate(GeneratePlaylistCommand command) {
        log.info("Generating playlist from prompt, correlationId={}", command.correlationId());

        User user = userRepositoryPort.findById(currentUserPort.getCurrentUserId())
                .orElseThrow(() -> new UnauthorizedException("User not found — please log in again"));
        OAuthToken token = spotifyCredentialsPort.ensureValidToken(user);

        PlaylistIntent intent = aiClientPort.extractIntent(command.prompt());
        try {
            playlistCompositionService.validateIntentFeasibility(intent);
        } catch (IllegalArgumentException ex) {
            throw new ValidationException(ex.getMessage());
        }

        PlaylistPlanningResult planned = aiPlannerPort.planPlaylist(
                command.prompt(), intent, user.getId(), token, command.correlationId());

        if (planned.playlistCreatedByTools()) {
            if (!planned.playlistHasTracks()) {
                throw new ValidationException(
                        "tracks",
                        "Playlist was created but no tracks were added");
            }
            Playlist created = planned.playlist();
            log.info("AI playlist created via tools: id={} name='{}' tracks={}",
                    created.getId().value(), created.getName(), created.getTracks().size());
            return toResult(created, planned, intent);
        }

        List<Track> selected = selectTracks(command.prompt(), intent, planned, command.correlationId());
        if (selected.isEmpty()) {
            throw new ValidationException("search", "No Spotify tracks found for the extracted intent");
        }
        if (selected.size() < intent.getMaxTracks()) {
            log.warn(
                    "Requested {} tracks but only selected {}; creating playlist with available matches",
                    intent.getMaxTracks(), selected.size());
        }

        Playlist playlist = Playlist.builder()
                .ownerId(user.getId())
                .name(intent.getTitle())
                .description(intent.getDescription())
                .tracks(new ArrayList<>(selected))
                .createdAt(Instant.now())
                .build();

        Playlist created = spotifyClientPort.createPlaylist(playlist, token);
        log.info("AI playlist created: id={} name='{}' requested={} selected={}",
                created.getId().value(), created.getName(), intent.getMaxTracks(), selected.size());

        return toResult(created, planned, intent);
    }

    /**
     * AI selection with Java validation; deterministic round-robin fallback.
     */
    List<Track> selectTracks(
            String prompt,
            PlaylistIntent intent,
            PlaylistPlanningResult planned,
            String correlationId) {
        List<Track> candidates = planned.candidateTracks();
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }

        List<CandidateTrackView> views = candidateSelectionValidator.toViews(candidates);
        try {
            AiTrackSelectionProposal proposal = aiCandidateSelectionPort.proposeSelection(
                    prompt, intent, views, intent.getMaxTracks(), correlationId);
            CandidateSelectionResult validated = candidateSelectionValidator.validate(
                    proposal, candidates, intent.getMaxTracks());
            selectionObservability.recordAccepted(validated.acceptedCount());
            selectionObservability.recordRejected(
                    validated.rejectedUnknownCount() + validated.duplicateCount() + validated.truncatedCount());
            log.info(
                    "Candidate selection validated: presented={} proposed={} accepted={} rejectedUnknown={} duplicates={} truncated={} correlationId={}",
                    validated.presentedCandidateCount(),
                    validated.proposedIdCount(),
                    validated.acceptedCount(),
                    validated.rejectedUnknownCount(),
                    validated.duplicateCount(),
                    validated.truncatedCount(),
                    correlationId);
            if (!validated.isEmpty()) {
                return validated.selectedTracks();
            }
            log.warn("AI selection empty after validation; using round-robin fallback, correlationId={}",
                    correlationId);
        } catch (RuntimeException ex) {
            log.warn(
                    "AI candidate selection failed ({}), using round-robin fallback, correlationId={}",
                    ex.getClass().getSimpleName(),
                    correlationId);
        }

        selectionObservability.recordFallback();
        return playlistCompositionService.selectRoundRobin(candidates, intent.getMaxTracks());
    }

    private PlaylistGenerationResult toResult(
            Playlist created, PlaylistPlanningResult planned, PlaylistIntent intent) {
        return PlaylistGenerationResult.builder()
                .playlistId(created.getId().value())
                .playlistName(created.getName())
                .playlistUrl(created.getSpotifyUrl())
                .trackCount(created.getTracks().size())
                .status(GenerationStatus.COMPLETED)
                .tracks(created.getTracks().stream().map(this::toSummary).toList())
                .searchDiagnostics(planned.diagnostics())
                .extractedTitle(intent.getTitle())
                .extractedArtists(intent.getArtists())
                .requestedTrackCount(intent.getMaxTracks())
                .completedAt(Instant.now())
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
