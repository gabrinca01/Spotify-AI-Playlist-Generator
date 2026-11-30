package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic mapping from {@link PlaylistIntent} to search-tool requests.
 *
 * <p>Used when the LLM does not issue tool calls, and as a spec for how intent
 * becomes one catalog search per artist (or a single genre/year search).
 */
public final class PlaylistIntentSearchMapper {

    private PlaylistIntentSearchMapper() {}

    public static List<TrackSearchToolRequest> from(PlaylistIntent intent) {
        int perArtist = candidatesPerArtist(intent);
        Integer yearFrom = intent.getYearRange() == null ? null : intent.getYearRange().startYear();
        Integer yearTo = intent.getYearRange() == null ? null : intent.getYearRange().endYear();
        String genre = intent.getGenres().isEmpty() ? null : intent.getGenres().getFirst();

        if (!intent.getArtists().isEmpty()) {
            List<TrackSearchToolRequest> requests = new ArrayList<>();
            for (String artist : intent.getArtists()) {
                requests.add(new TrackSearchToolRequest(
                        artist, null, null, genre, yearFrom, yearTo, perArtist));
            }
            return List.copyOf(requests);
        }
        return List.of(new TrackSearchToolRequest(
                null, null, null, genre, yearFrom, yearTo, intent.getMaxTracks()));
    }

    static int candidatesPerArtist(PlaylistIntent intent) {
        int artistCount = Math.max(1, intent.getArtists().size());
        int share = (int) Math.ceil((double) intent.getMaxTracks() / artistCount);
        return Math.min(TrackSearchCriteria.MAX_LIMIT, Math.max(share + 3, 10));
    }
}
