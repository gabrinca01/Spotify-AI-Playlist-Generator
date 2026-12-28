package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.TrackSearchDiagnostic;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.application.search.SearchCoverage;
import com.gabriele.spotifyai.application.search.SearchCriteriaFactory;
import com.gabriele.spotifyai.application.search.SearchDimension;
import com.gabriele.spotifyai.application.search.SearchExecutionResult;
import com.gabriele.spotifyai.application.search.SearchExecutionSettings;
import com.gabriele.spotifyai.application.search.SearchPlan;
import com.gabriele.spotifyai.application.search.SearchPlanStep;
import com.gabriele.spotifyai.application.search.SearchStepRole;
import com.gabriele.spotifyai.application.tool.PlaylistIntentSearchMapper;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
import com.gabriele.spotifyai.domain.service.PlaylistCompositionService;
import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Executes the application-owned search plan.
 *
 * <p>Mandatory searches always run before candidate selection. Bounded Java
 * expansion may run afterwards when the filtered pool is still short. The
 * planner does not choose these searches.
 */
@Slf4j
@Service
@FullApplicationOnly
@RequiredArgsConstructor
public class MandatorySearchService {

    private final SpotifyClientPort spotifyClientPort;
    private final PlaylistCompositionService playlistCompositionService;
    private final SearchExecutionSettings searchExecutionSettings;

    public SearchExecutionResult execute(PlaylistIntent intent, OAuthToken token, String correlationId) {
        SearchPlan plan = PlaylistIntentSearchMapper.plan(intent, searchExecutionSettings);
        if (plan.mandatorySteps().isEmpty()) {
            throw new ValidationException("search", "No searchable criteria were derived from the extracted intent");
        }

        Map<String, Track> unique = new LinkedHashMap<>();
        List<TrackSearchDiagnostic> diagnostics = new ArrayList<>();
        int executedMandatory = 0;
        int executedExpansion = 0;
        int totalSearches = 0;

        for (SearchPlanStep step : plan.mandatorySteps()) {
            if (totalSearches >= searchExecutionSettings.maxTotalSearches()) {
                break;
            }
            executeStep(step, intent, token, unique, diagnostics, correlationId);
            executedMandatory++;
            totalSearches++;
        }

        int candidateTarget = candidateTarget(intent);
        List<Track> filtered = playlistCompositionService.applyHardFilters(List.copyOf(unique.values()), intent);
        boolean expansionExhausted = true;
        if (filtered.size() < candidateTarget) {
            List<SearchPlanStep> expansion = new ArrayList<>(plan.expansionSteps());
            expansion.addAll(inspirationArtistSteps(intent, unique.values(), expansion.size()));
            for (SearchPlanStep step : expansion) {
                if (executedExpansion >= searchExecutionSettings.maxOptionalSearches()
                        || totalSearches >= searchExecutionSettings.maxTotalSearches()) {
                    break;
                }
                executeStep(step, intent, token, unique, diagnostics, correlationId);
                executedExpansion++;
                totalSearches++;
                filtered = playlistCompositionService.applyHardFilters(List.copyOf(unique.values()), intent);
                if (filtered.size() >= candidateTarget
                        || unique.size() >= searchExecutionSettings.maxUniqueCandidates()) {
                    break;
                }
            }
            expansionExhausted = executedExpansion >= expansion.size()
                    || executedExpansion >= searchExecutionSettings.maxOptionalSearches()
                    || totalSearches >= searchExecutionSettings.maxTotalSearches()
                    || filtered.size() >= candidateTarget;
        }

        SearchCoverage coverage = new SearchCoverage(
                plan.mandatorySteps().size(),
                executedMandatory,
                executedExpansion,
                unique.size(),
                filtered.size(),
                candidateTarget,
                expansionExhausted);
        log.info(
                "Search plan executed: mandatory={}/{} expansion={} unique={} filtered={} target={} correlationId={}",
                coverage.executedMandatorySearches(),
                coverage.plannedMandatorySearches(),
                coverage.executedExpansionSearches(),
                coverage.uniqueCandidates(),
                coverage.filteredCandidates(),
                coverage.candidateTarget(),
                correlationId);
        return new SearchExecutionResult(List.copyOf(unique.values()), diagnostics, coverage);
    }

    private void executeStep(
            SearchPlanStep step,
            PlaylistIntent intent,
            OAuthToken token,
            Map<String, Track> unique,
            List<TrackSearchDiagnostic> diagnostics,
            String correlationId) {
        rejectInventedArtist(step, intent);
        TrackSearchCriteria criteria = SearchCriteriaFactory.toCriteria(step.request());
        List<Track> tracks = spotifyClientPort.searchTracks(criteria, token);
        if (tracks == null) {
            tracks = List.of();
        }
        for (Track track : tracks) {
            if (track == null || track.getId() == null) {
                continue;
            }
            if (unique.size() >= searchExecutionSettings.maxUniqueCandidates()
                    && !unique.containsKey(track.getId().value())) {
                break;
            }
            unique.putIfAbsent(track.getId().value(), track);
        }
        String summary = SearchCriteriaFactory.summarize(criteria);
        diagnostics.add(TrackSearchDiagnostic.builder()
                .inputQuery(summary)
                .spotifyQuery(summary)
                .candidates(tracks.stream().map(this::toSummary).toList())
                .selected(tracks.isEmpty() ? null : toSummary(tracks.getFirst()))
                .build());
        log.info(
                "Executed {} search dimension={} query='{}' hits={} correlationId={}",
                step.role(), step.dimension(), summary, tracks.size(), correlationId);
    }

    private void rejectInventedArtist(SearchPlanStep step, PlaylistIntent intent) {
        String artist = step.request().artist();
        if (artist == null || artist.isBlank()) {
            return;
        }
        if (step.dimension() == SearchDimension.INSPIRATION_ARTIST) {
            return;
        }
        String needle = artist.trim().toLowerCase(Locale.ROOT);
        boolean allowed = PlaylistIntentSearchMapper.requiredArtists(intent).stream()
                .anyMatch(name -> name.equalsIgnoreCase(artist.trim()))
                || intent.getPreferredArtists().stream().anyMatch(name -> name.equalsIgnoreCase(artist.trim()))
                || intent.getArtists().stream().anyMatch(name -> name.toLowerCase(Locale.ROOT).equals(needle));
        if (!allowed) {
            throw new ValidationException(
                    "search",
                    "Search plan cannot introduce an artist that the intent did not name: " + artist);
        }
    }

    private List<SearchPlanStep> inspirationArtistSteps(
            PlaylistIntent intent, Iterable<Track> collected, int offset) {
        if (intent.getInspirationTracks().isEmpty()) {
            return List.of();
        }
        Set<String> artists = new LinkedHashSet<>();
        for (Track track : collected) {
            if (track.getName() == null || track.getArtist() == null) {
                continue;
            }
            boolean inspiration = intent.getInspirationTracks().stream()
                    .anyMatch(name -> track.getName().toLowerCase(Locale.ROOT)
                            .contains(name.toLowerCase(Locale.ROOT)));
            if (inspiration && intent.getExcludedArtists().stream()
                    .noneMatch(excluded -> excluded.equalsIgnoreCase(track.getArtist()))) {
                artists.add(track.getArtist());
            }
        }
        List<SearchPlanStep> steps = new ArrayList<>();
        Integer yearFrom = intent.getYearRange() == null ? null : intent.getYearRange().startYear();
        Integer yearTo = intent.getYearRange() == null ? null : intent.getYearRange().endYear();
        int index = offset;
        for (String artist : artists) {
            steps.add(new SearchPlanStep(
                    "inspiration-artist-" + index,
                    SearchDimension.INSPIRATION_ARTIST,
                    SearchStepRole.EXPANSION,
                    new TrackSearchToolRequest(
                            artist, null, null, null, null, yearFrom, yearTo, intent.getMaxTracks())));
            index++;
        }
        return steps;
    }

    private static int candidateTarget(PlaylistIntent intent) {
        int minimum = intent.getMinTracks() == null ? 0 : intent.getMinTracks();
        return Math.max(intent.getMaxTracks(), minimum);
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
