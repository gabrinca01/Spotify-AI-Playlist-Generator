package com.gabriele.spotifyai.domain.service;

import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
        List<Track> selected = selectRoundRobin(candidates, maxTracks);
        if (durationConstraint == null) {
            return selected;
        }
        return fitDuration(selected, durationConstraint, "approximate");
    }

    /**
     * Picks up to {@code maxTracks} unique tracks, cycling through candidate order.
     *
     * <p>When candidates were collected artist-by-artist, this keeps a mix instead of
     * filling the playlist from only the first artist.
     */
    public List<Track> selectRoundRobin(List<Track> candidates, int maxTracks) {
        return selectRoundRobin(candidates, maxTracks, null);
    }

    public List<Track> selectRoundRobin(List<Track> candidates, int maxTracks, Integer maxTracksPerArtist) {
        if (candidates == null || candidates.isEmpty() || maxTracks <= 0) {
            return List.of();
        }

        LinkedHashMap<String, java.util.Deque<Track>> byArtist = new LinkedHashMap<>();
        for (Track track : candidates) {
            String key = artistKey(track);
            byArtist.computeIfAbsent(key, ignored -> new java.util.ArrayDeque<>()).add(track);
        }

        List<Track> selected = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        boolean progressed = true;
        while (selected.size() < maxTracks && progressed) {
            progressed = false;
            for (Map.Entry<String, java.util.Deque<Track>> entry : byArtist.entrySet()) {
                java.util.Deque<Track> bucket = entry.getValue();
                while (!bucket.isEmpty()) {
                    Track next = bucket.removeFirst();
                    if (maxTracksPerArtist != null
                            && counts.getOrDefault(entry.getKey(), 0) >= maxTracksPerArtist) {
                        continue;
                    }
                    if (seen.add(next.getId().value())) {
                        selected.add(next);
                        counts.merge(entry.getKey(), 1, Integer::sum);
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

    public List<Track> enforceArtistCap(List<Track> selected, Integer maxTracksPerArtist) {
        if (selected == null || selected.isEmpty() || maxTracksPerArtist == null || maxTracksPerArtist <= 0) {
            return selected == null ? List.of() : List.copyOf(selected);
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<Track> kept = new ArrayList<>();
        for (Track track : selected) {
            String key = artistKey(track);
            int next = counts.getOrDefault(key, 0) + 1;
            if (next > maxTracksPerArtist) {
                continue;
            }
            counts.put(key, next);
            kept.add(track);
        }
        return List.copyOf(kept);
    }

    public List<Track> includeRequiredTracks(List<Track> selected, List<Track> candidates, PlaylistIntent intent) {
        if (intent.getRequiredTracks().isEmpty()) {
            return selected == null ? List.of() : List.copyOf(selected);
        }
        List<Track> result = new ArrayList<>(selected == null ? List.of() : selected);
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (Track track : result) {
            if (track.getId() != null) {
                seen.add(track.getId().value());
            }
        }
        for (String required : intent.getRequiredTracks()) {
            if (containsRequiredTrack(result, required)) {
                continue;
            }
            Track match = findRequiredTrack(candidates, required);
            if (match != null && match.getId() != null && seen.add(match.getId().value())) {
                result.add(0, match);
            }
        }
        return List.copyOf(result);
    }

    public boolean hasRequiredCoverage(List<Track> selected, PlaylistIntent intent) {
        if (selected == null) {
            return intent.getRequiredTracks().isEmpty() && intent.getRequiredArtists().isEmpty();
        }
        for (String required : intent.getRequiredTracks()) {
            if (!containsRequiredTrack(selected, required)) {
                return false;
            }
        }
        int minimum = intent.getMinTracksPerRequiredArtist() == null
                ? (intent.getRequiredArtists().isEmpty() ? 0 : 1)
                : intent.getMinTracksPerRequiredArtist();
        if (minimum <= 0) {
            return true;
        }
        for (String artist : intent.getRequiredArtists()) {
            int count = 0;
            for (Track track : selected) {
                if (matchesAny(track.getArtist(), List.of(artist))) {
                    count++;
                }
            }
            if (count < minimum) {
                return false;
            }
        }
        return true;
    }

    /**
     * Removes candidates that violate hard constraints that Java can verify.
     */
    public List<Track> applyHardFilters(List<Track> candidates, PlaylistIntent intent) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<Track> filtered = new ArrayList<>();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (Track track : candidates) {
            if (track == null || track.getId() == null || !seen.add(track.getId().value())) {
                continue;
            }
            if (intent.getYearRange() != null && track.getReleaseYear() != null
                    && !track.matchesYearRange(intent.getYearRange())) {
                continue;
            }
            if (Boolean.TRUE.equals(intent.getAvoidExplicit()) && track.isExplicit()) {
                continue;
            }
            if (intent.getMaxTrackDurationMinutes() != null
                    && track.getDurationMs() > intent.getMaxTrackDurationMinutes() * 60_000) {
                continue;
            }
            if (matchesAny(track.getArtist(), intent.getExcludedArtists())) {
                continue;
            }
            if (matchesAny(track.getName(), intent.getExcludedTracks())
                    || matchesAny(track.getName(), intent.getInspirationTracks())) {
                continue;
            }
            if (containsExcludedVersion(track, intent.getExcludedVersions())) {
                continue;
            }
            filtered.add(track);
        }
        return List.copyOf(filtered);
    }

    public List<Track> applySequencing(List<Track> selected, PlaylistIntent intent) {
        if (selected == null || selected.isEmpty()) {
            return List.of();
        }
        List<Track> ordered = new ArrayList<>(selected);
        if (Boolean.TRUE.equals(intent.getAvoidConsecutiveSameArtist())) {
            ordered = spreadArtists(ordered);
        }
        moveMatch(ordered, intent.getStartWith(), true);
        moveMatch(ordered, intent.getEndWith(), false);
        return List.copyOf(ordered);
    }

    public List<Track> fitDuration(List<Track> selected, DurationConstraint duration, String mode) {
        if (selected == null || selected.isEmpty() || duration == null) {
            return selected == null ? List.of() : List.copyOf(selected);
        }
        int targetMs = duration.minutes() * 60_000;
        int maxMs = "maximum".equals(mode) || "exact".equals(mode) ? targetMs : (int) (targetMs * 1.15);
        List<Track> fitted = new ArrayList<>();
        int total = 0;
        for (Track track : selected) {
            if (!fitted.isEmpty() && total + track.getDurationMs() > maxMs) {
                break;
            }
            fitted.add(track);
            total += track.getDurationMs();
            if (total >= targetMs && !"maximum".equals(mode)) {
                break;
            }
        }
        return List.copyOf(fitted);
    }

    /**
     * Filters candidate tracks by year range constraint.
     */
    public List<Track> filterByYearRange(List<Track> candidates, YearRange yearRange) {
        if (candidates == null || yearRange == null) {
            return candidates == null ? List.of() : List.copyOf(candidates);
        }
        return candidates.stream()
                .filter(track -> track.getReleaseYear() == null || track.matchesYearRange(yearRange))
                .toList();
    }

    /**
     * Validates that an intent can produce a meaningful playlist.
     */
    public void validateIntentFeasibility(PlaylistIntent intent) {
        intent.validate();
    }

    private static List<Track> spreadArtists(List<Track> tracks) {
        LinkedHashMap<String, java.util.Deque<Track>> byArtist = new LinkedHashMap<>();
        for (Track track : tracks) {
            byArtist.computeIfAbsent(artistKey(track), ignored -> new java.util.ArrayDeque<>()).add(track);
        }
        List<Track> ordered = new ArrayList<>();
        boolean progressed = true;
        while (progressed) {
            progressed = false;
            for (java.util.Deque<Track> bucket : byArtist.values()) {
                if (!bucket.isEmpty()) {
                    ordered.add(bucket.removeFirst());
                    progressed = true;
                }
            }
        }
        return ordered;
    }

    private static void moveMatch(List<Track> tracks, String needle, boolean toFront) {
        if (needle == null || needle.isBlank() || tracks.isEmpty()) {
            return;
        }
        String wanted = needle.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < tracks.size(); i++) {
            Track track = tracks.get(i);
            if (contains(track.getName(), wanted) || contains(track.getArtist(), wanted)) {
                tracks.remove(i);
                if (toFront) {
                    tracks.add(0, track);
                } else {
                    tracks.add(track);
                }
                return;
            }
        }
    }

    private static boolean containsExcludedVersion(Track track, List<String> excludedVersions) {
        if (excludedVersions == null || excludedVersions.isEmpty()) {
            return false;
        }
        String haystack = ((track.getName() == null ? "" : track.getName()) + " "
                + (track.getAlbum() == null ? "" : track.getAlbum())).toLowerCase(Locale.ROOT);
        for (String version : excludedVersions) {
            if (version != null && !version.isBlank() && haystack.contains(version.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesAny(String value, List<String> needles) {
        if (value == null || needles == null) {
            return false;
        }
        String haystack = value.toLowerCase(Locale.ROOT);
        for (String needle : needles) {
            if (needle != null && !needle.isBlank() && haystack.contains(needle.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static String artistKey(Track track) {
        return track.getArtist() == null || track.getArtist().isBlank() ? "unknown" : track.getArtist();
    }

    private static boolean containsRequiredTrack(List<Track> tracks, String required) {
        return findRequiredTrack(tracks, required) != null;
    }

    private static Track findRequiredTrack(List<Track> tracks, String required) {
        if (tracks == null || required == null || required.isBlank()) {
            return null;
        }
        String needle = required.trim().toLowerCase(Locale.ROOT);
        for (Track track : tracks) {
            if (contains(track.getName(), needle)) {
                return track;
            }
        }
        return null;
    }
}
