package com.gabriele.spotifyai.application.tool;

import com.gabriele.spotifyai.application.dto.result.TrackSearchDiagnostic;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.application.dto.tool.ToolTrackView;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolRequest;
import com.gabriele.spotifyai.application.dto.tool.TrackSearchToolResult;
import com.gabriele.spotifyai.application.port.out.SpotifyClientPort;
import com.gabriele.spotifyai.domain.playlist.Track;
import com.gabriele.spotifyai.domain.playlist.TrackSearchCriteria;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Year;
import java.util.List;

/**
 * Application tool: search the Spotify catalog with semantic filters.
 *
 * <p><strong>When to use:</strong> the user wants tracks matching artist, title, album,
 * genre, and/or year. Call once per distinct filter set (e.g. one call per artist).
 *
 * <p><strong>When not to use:</strong> creating playlists, adding tracks, fetching
 * another user's library, or constructing Spotify HTTP URLs.
 *
 * <p>Required: at least one of artist, track, album, genre, yearFrom/yearTo.
 * Optional: all other fields. {@code limit} defaults to 10, max 30.
 */
@Slf4j
@FullApplicationOnly
@Component
@RequiredArgsConstructor
public class SearchSpotifyTracksTool implements AiTool {

    public static final String NAME = "search_spotify_tracks";

    public static final String DESCRIPTION = """
            Search the Spotify catalog for candidate tracks using semantic filters. \
            Use this when you need songs matching an artist, genre, era, album, or title. \
            Results are candidates, not the final playlist. You may call this more than once. \
            Do NOT use this to create playlists or add tracks. \
            Do NOT pass URLs, HTTP paths, user ids, or OAuth tokens. \
            Call once per artist when several artists are requested.""";

    private final SpotifyClientPort spotifyClientPort;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return DESCRIPTION;
    }

    @Override
    public Class<?> inputType() {
        return TrackSearchToolRequest.class;
    }

    @Override
    public Object execute(Object arguments, AiToolExecutionContext context) {
        TrackSearchToolRequest request = (TrackSearchToolRequest) arguments;
        if (request == null) {
            throw new ValidationException("tool", "search_spotify_tracks requires arguments");
        }
        TrackSearchCriteria criteria = toCriteria(request);
        List<Track> tracks = spotifyClientPort.searchTracks(criteria, context.token());
        context.recordTracks(tracks);
        String summary = summarize(criteria);
        context.recordDiagnostic(TrackSearchDiagnostic.builder()
                .inputQuery(summary)
                .spotifyQuery(summary)
                .candidates(tracks.stream().map(this::toSummary).toList())
                .selected(tracks.isEmpty() ? null : toSummary(tracks.getFirst()))
                .build());
        if (tracks.isEmpty()) {
            log.info("search_spotify_tracks returned no tracks for {}", summary);
            return TrackSearchToolResult.empty(summary);
        }
        return new TrackSearchToolResult(
                summary,
                tracks.size(),
                tracks.stream().map(this::toView).toList());
    }

    TrackSearchCriteria toCriteria(TrackSearchToolRequest request) {
        YearRange yearRange = mapYearRange(request.yearFrom(), request.yearTo());
        try {
            return new TrackSearchCriteria(
                    request.artist(),
                    request.track(),
                    request.album(),
                    request.genre(),
                    yearRange,
                    request.limit() == null ? TrackSearchCriteria.DEFAULT_LIMIT : request.limit());
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("search_spotify_tracks", ex.getMessage());
        }
    }

    YearRange mapYearRange(Integer yearFrom, Integer yearTo) {
        if (yearFrom == null && yearTo == null) {
            return null;
        }
        int current = Year.now().getValue();
        int start = yearFrom == null ? yearTo : yearFrom;
        int end = yearTo == null ? yearFrom : yearTo;
        if (start < 1900 || end > current || start > end) {
            throw new ValidationException(
                    "yearFrom",
                    "Year range must be between 1900 and %d with yearFrom <= yearTo".formatted(current));
        }
        return new YearRange(start, end);
    }

    private ToolTrackView toView(Track track) {
        return new ToolTrackView(
                track.getId().value(),
                track.getName(),
                track.getArtist(),
                track.getAlbum(),
                track.getDurationMs(),
                track.getReleaseYear());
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

    private static String summarize(TrackSearchCriteria criteria) {
        StringBuilder builder = new StringBuilder();
        append(builder, "artist", criteria.artist());
        append(builder, "track", criteria.track());
        append(builder, "album", criteria.album());
        append(builder, "genre", criteria.genre());
        if (criteria.yearRange() != null) {
            append(builder, "year",
                    criteria.yearRange().startYear() + "-" + criteria.yearRange().endYear());
        }
        append(builder, "limit", String.valueOf(criteria.limit()));
        return builder.toString();
    }

    private static void append(StringBuilder builder, String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (!builder.isEmpty()) {
            builder.append(' ');
        }
        builder.append(key).append('=').append(value);
    }
}
