package com.gabriele.spotifyai.domain.service;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;

import java.util.List;

/**
 * Domain service for playlist composition business rules.
 *
 * <p>Encapsulates logic that doesn't naturally belong to a single aggregate,
 * such as track selection heuristics and duration fitting algorithms.
 */
public class PlaylistCompositionService {

    /**
     * Selects tracks from candidates to fit within a duration constraint.
     *
     * @param candidates         available tracks from Spotify search
     * @param durationConstraint target playlist duration
     * @param maxTracks          maximum number of tracks
     * @return selected tracks fitting the constraint
     */
    public List<Track> selectTracksForDuration(
            List<Track> candidates,
            DurationConstraint durationConstraint,
            int maxTracks) {
        return selectRoundRobin(candidates, maxTracks);
    }

    /**
     * Picks up to {@code maxTracks} unique tracks, cycling through candidate order.
     *
     * <p>When candidates were collected artist-by-artist, this keeps a mix instead of
     * filling the playlist from only the first artist.
     */
    public List<Track> selectRoundRobin(List<Track> candidates, int maxTracks) {
        if (candidates == null || candidates.isEmpty() || maxTracks <= 0) {
            return List.of();
        }

        java.util.LinkedHashMap<String, java.util.Deque<Track>> byArtist = new java.util.LinkedHashMap<>();
        for (Track track : candidates) {
            String key = track.getArtist() == null || track.getArtist().isBlank()
                    ? "unknown"
                    : track.getArtist();
            byArtist.computeIfAbsent(key, ignored -> new java.util.ArrayDeque<>()).add(track);
        }

        List<Track> selected = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        boolean progressed = true;
        while (selected.size() < maxTracks && progressed) {
            progressed = false;
            for (java.util.Deque<Track> bucket : byArtist.values()) {
                while (!bucket.isEmpty()) {
                    Track next = bucket.removeFirst();
                    if (seen.add(next.getId().value())) {
                        selected.add(next);
                        progressed = true;
                        break;
                    }
                }
                if (selected.size() >= maxTracks) {
                    break;
                }
            }
        }
        return List.copyOf(selected);
    }

    /**
     * Filters candidate tracks by year range constraint.
     *
     * @param candidates candidate tracks
     * @param yearRange  the year range filter
     * @return filtered tracks
     */
    public List<Track> filterByYearRange(List<Track> candidates, YearRange yearRange) {
        // TODO: implement filtering with fallback strategy when too few matches
        return List.of();
    }

    /**
     * Validates that an intent can produce a meaningful playlist.
     *
     * @param intent the structured intent
     * @throws IllegalArgumentException if intent cannot yield results
     */
    public void validateIntentFeasibility(PlaylistIntent intent) {
        intent.validate();
        // TODO: check at least one searchable criterion exists
    }
}
