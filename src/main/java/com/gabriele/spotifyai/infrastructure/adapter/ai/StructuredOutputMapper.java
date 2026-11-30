package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Maps AI structured JSON output to domain {@link PlaylistIntent}.
 */
@FullApplicationOnly
@Component
public class StructuredOutputMapper {

    private static final int DEFAULT_MAX_TRACKS = 10;
    private static final int MAX_TRACKS_CAP = 30;

    /**
     * Maps JSON node to domain PlaylistIntent.
     */
    public PlaylistIntent mapToIntent(JsonNode json) {
        if (json == null || json.isMissingNode() || json.isNull()) {
            throw new AiServiceException("AI response JSON is empty");
        }
        try {
            List<String> artists = getStringList(json, "artists");
            int maxTracks = clampMaxTracks(json.path("maxTracks").asInt(DEFAULT_MAX_TRACKS));
            PlaylistIntent intent = PlaylistIntent.builder()
                    .title(getTextOrThrow(json, "title"))
                    .description(blankToNull(getText(json, "description")))
                    .genres(getStringList(json, "genres"))
                    .moods(getStringList(json, "moods"))
                    .artists(artists)
                    .yearRange(mapYearRange(json.get("yearRange")))
                    .durationConstraint(mapDuration(json))
                    .maxTracks(maxTracks)
                    .build();
            if (intent.getArtists().isEmpty()
                    && intent.getGenres().isEmpty()
                    && intent.getMoods().isEmpty()
                    && intent.getYearRange() == null) {
                throw new AiServiceException(
                        "AI response must include at least one search criterion (artist, genre, mood, or year)");
            }
            intent.validate();
            return intent;
        } catch (AiServiceException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            throw new AiServiceException(ex.getMessage(), ex);
        } catch (Exception e) {
            throw new AiServiceException("Failed to map AI response to PlaylistIntent", e);
        }
    }

    private String getTextOrThrow(JsonNode json, String field) {
        String value = json.path(field).asText("").trim();
        if (value.isBlank()) {
            throw new AiServiceException("AI response missing required field: " + field);
        }
        return value;
    }

    private String getText(JsonNode json, String field) {
        String value = json.path(field).asText(null);
        return value == null ? null : value.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private List<String> getStringList(JsonNode json, String field) {
        JsonNode node = json.path(field);
        if (!node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            String text = item.asText(null);
            if (text != null && !text.isBlank()) {
                values.add(text.trim());
            }
        }
        return List.copyOf(values);
    }

    private YearRange mapYearRange(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        int start = node.path("start").asInt(node.path("startYear").asInt(0));
        int end = node.path("end").asInt(node.path("endYear").asInt(0));
        if (start <= 0 || end <= 0) {
            return null;
        }
        return new YearRange(start, end);
    }

    private DurationConstraint mapDuration(JsonNode json) {
        int minutes = json.path("durationMinutes").asInt(0);
        if (minutes <= 0) {
            return null;
        }
        return new DurationConstraint(minutes);
    }

    private int clampMaxTracks(int maxTracks) {
        if (maxTracks <= 0) {
            return DEFAULT_MAX_TRACKS;
        }
        return Math.min(maxTracks, MAX_TRACKS_CAP);
    }
}
