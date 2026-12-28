package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.dto.result.CandidateSelectionResult;
import com.gabriele.spotifyai.application.dto.result.ExtractedIntentSummaryMapper;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.application.dto.tool.CandidateTrackView;
import com.gabriele.spotifyai.application.port.in.GeneratePlaylistUseCase;
import com.gabriele.spotifyai.application.port.out.AiCandidateSelectionPort;
import com.gabriele.spotifyai.application.port.out.AiClientPort;
import com.gabriele.spotifyai.application.port.out.AiSelectionObservabilityPort;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.port.out.SpotifyCredentialsPort;
import com.gabriele.spotifyai.application.port.out.UserRepositoryPort;
import com.gabriele.spotifyai.application.search.SearchCoverage;
import com.gabriele.spotifyai.application.search.SearchExecutionResult;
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
 * Playlist generation orchestration.
 *
 * <p>Single pipeline: extract intent, execute the Java search plan, hard-filter
 * candidates, AI-select, Java-validate, then create and populate the playlist.
 *
 * <p>No {@code @Transactional}: AI and Spotify HTTP must not hold a database transaction.
 */
@Slf4j
@FullApplicationOnly
@Service
@RequiredArgsConstructor
public class GeneratePlaylistService implements GeneratePlaylistUseCase {

    private final AiClientPort aiClientPort;
    private final AiCandidateSelectionPort aiCandidateSelectionPort;
    private final CandidateSelectionValidator candidateSelectionValidator;
    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepositoryPort;
    private final SpotifyCredentialsPort spotifyCredentialsPort;
    private final SpotifyClientPort spotifyClientPort;
    private final PlaylistCompositionService playlistCompositionService;
    private final MandatorySearchService mandatorySearchService;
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
        if (intent.isClarificationNeeded()) {
            throw new ValidationException("clarification", intent.getClarificationQuestion());
        }

        SearchExecutionResult searched = mandatorySearchService.execute(intent, token, command.correlationId());
        SearchCoverage coverage = searched.coverage();
        if (!coverage.mandatorySearchComplete()) {
            throw new ValidationException(
                    "search",
                    "Mandatory search plan did not complete. Executed %d of %d required searches."
                            .formatted(coverage.executedMandatorySearches(), coverage.plannedMandatorySearches()));
        }

        List<Track> selected = selectTracks(
                command.prompt(), intent, searched.candidateTracks(), command.correlationId());
        if (selected.isEmpty()) {
            throw new ValidationException("search", "No Spotify tracks found for the extracted intent");
        }
        List<Track> eligible = playlistCompositionService.applyHardFilters(searched.candidateTracks(), intent);
        selected = playlistCompositionService.applyHardFilters(selected, intent);
        selected = playlistCompositionService.includeRequiredTracks(selected, eligible, intent);
        selected = playlistCompositionService.enforceArtistCap(selected, intent.getMaxTracksPerArtist());
        if (selected.size() > intent.getMaxTracks()) {
            selected = selected.subList(0, intent.getMaxTracks());
        }
        requireSatisfiedIntent(intent, selected, coverage);
        if (selected.size() < intent.getMaxTracks()) {
            log.warn(
                    "Requested {} tracks but only selected {}; creating playlist with available matches",
                    intent.getMaxTracks(), selected.size());
        }
        selected = playlistCompositionService.applySequencing(selected, intent);
        if (intent.getDurationConstraint() != null) {
            selected = playlistCompositionService.fitDuration(
                    selected, intent.getDurationConstraint(), intent.getDurationMode());
            requireSatisfiedIntent(intent, selected, coverage);
        }

        Playlist playlist = Playlist.builder()
                .ownerId(user.getId())
                .name(intent.getTitle())
                .description(intent.getDescription())
                .tracks(new ArrayList<>(selected))
                .createdAt(Instant.now())
                .build();

        Playlist created = spotifyClientPort.createPlaylist(playlist, token);
        log.info("Playlist created: id={} name='{}' requested={} selected={} correlationId={}",
                created.getId().value(), created.getName(), intent.getMaxTracks(), selected.size(),
                command.correlationId());

        return toResult(created, searched, intent);
    }

    /**
     * AI selection with Java validation; deterministic round-robin fallback.
     */
    List<Track> selectTracks(
            String prompt,
            PlaylistIntent intent,
            List<Track> candidateTracks,
            String correlationId) {
        List<Track> candidates = playlistCompositionService.applyHardFilters(candidateTracks, intent);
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
        return playlistCompositionService.selectRoundRobin(
                candidates, intent.getMaxTracks(), intent.getMaxTracksPerArtist());
    }

    private void requireSatisfiedIntent(PlaylistIntent intent, List<Track> selected, SearchCoverage coverage) {
        int minimum = intent.getMinTracks() != null ? intent.getMinTracks() : 0;
        if (intent.requiresExactTrackCount() && selected.size() < intent.getMaxTracks()) {
            throw new ValidationException(
                    "tracks",
                    "Could not satisfy the exact track count of %d without relaxing hard constraints. Found %d valid tracks."
                            .formatted(intent.getMaxTracks(), selected.size()));
        }
        if (minimum > 0 && selected.size() < minimum) {
            throw new ValidationException(
                    "tracks",
                    "Could not satisfy the minimum track count of %d without relaxing hard constraints. Found %d valid tracks."
                            .formatted(minimum, selected.size()));
        }
        if (!playlistCompositionService.hasRequiredCoverage(selected, intent)) {
            throw new ValidationException(
                    "tracks",
                    "Could not satisfy required artists or tracks without relaxing hard constraints");
        }
        if (!intent.requiresExactTrackCount()
                && minimum == 0
                && selected.size() < intent.getMaxTracks()
                && coverage != null
                && !coverage.mandatorySearchComplete()) {
            throw new ValidationException(
                    "search",
                    "Cannot return a short playlist before the mandatory search plan has completed");
        }
    }

    private PlaylistGenerationResult toResult(
            Playlist created, SearchExecutionResult searched, PlaylistIntent intent) {
        return PlaylistGenerationResult.builder()
                .playlistId(created.getId().value())
                .playlistName(created.getName())
                .playlistUrl(created.getSpotifyUrl())
                .trackCount(created.getTracks().size())
                .status(GenerationStatus.COMPLETED)
                .tracks(created.getTracks().stream().map(this::toSummary).toList())
                .searchDiagnostics(searched.diagnostics())
                .extractedTitle(intent.getTitle())
                .extractedArtists(intent.getArtists())
                .requestedTrackCount(intent.getMaxTracks())
                .extractedIntent(ExtractedIntentSummaryMapper.from(intent))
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
