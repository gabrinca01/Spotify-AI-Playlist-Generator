package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.AiTrackSelectionProposal;
import com.gabriele.spotifyai.application.dto.result.CandidateSelectionResult;
import com.gabriele.spotifyai.application.dto.tool.CandidateTrackView;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackId;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Authoritative Java validation of AI track selections.
 *
 * <p><strong>Track-count policy:</strong>
 * <ul>
 *   <li>Unknown IDs — discarded (counted as rejected)</li>
 *   <li>Duplicates — first occurrence kept</li>
 *   <li>More than requested — truncated to {@code requestedTrackCount}</li>
 *   <li>Fewer than requested — accepted when candidates are scarce (caller may log)</li>
 * </ul>
 */
@Component
public class CandidateSelectionValidator {

    public static final int MAX_CANDIDATES_PRESENTED = 40;

    /**
     * Deduplicates candidates by track URI and caps list size for AI context.
     */
    public List<Track> prepareCandidates(List<Track> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        Map<String, Track> unique = new LinkedHashMap<>();
        for (Track track : candidates) {
            if (track == null || track.getId() == null) {
                continue;
            }
            unique.putIfAbsent(track.getId().value(), track);
            if (unique.size() >= MAX_CANDIDATES_PRESENTED) {
                break;
            }
        }
        return List.copyOf(unique.values());
    }

    public List<CandidateTrackView> toViews(List<Track> candidates) {
        return prepareCandidates(candidates).stream()
                .map(this::toView)
                .toList();
    }

    /**
     * Validates an untrusted AI proposal against the candidate set.
     */
    public CandidateSelectionResult validate(
            AiTrackSelectionProposal proposal,
            List<Track> candidates,
            int requestedTrackCount) {
        List<Track> prepared = prepareCandidates(candidates);
        Map<String, Track> byUri = new LinkedHashMap<>();
        for (Track track : prepared) {
            byUri.put(track.getId().value(), track);
        }

        int proposed = 0;
        int rejectedUnknown = 0;
        int duplicates = 0;
        Set<String> acceptedUris = new LinkedHashSet<>();
        List<Track> selected = new ArrayList<>();

        List<String> rawIds = proposal == null ? List.of() : proposal.selectedTrackIds();
        for (String raw : rawIds) {
            proposed++;
            String uri;
            try {
                uri = TrackId.parseUntrusted(raw).value();
            } catch (IllegalArgumentException | NullPointerException ex) {
                rejectedUnknown++;
                continue;
            }
            Track match = byUri.get(uri);
            if (match == null) {
                rejectedUnknown++;
                continue;
            }
            if (!acceptedUris.add(uri)) {
                duplicates++;
                continue;
            }
            selected.add(match);
        }

        int truncated = 0;
        int limit = Math.max(0, requestedTrackCount);
        if (limit > 0 && selected.size() > limit) {
            truncated = selected.size() - limit;
            selected = new ArrayList<>(selected.subList(0, limit));
        }

        return new CandidateSelectionResult(
                selected,
                prepared.size(),
                proposed,
                selected.size(),
                rejectedUnknown,
                duplicates,
                truncated);
    }

    private CandidateTrackView toView(Track track) {
        return new CandidateTrackView(
                track.getId().value(),
                track.getName(),
                track.getArtist(),
                track.getAlbum(),
                track.getDurationMs(),
                track.getReleaseYear());
    }
}
