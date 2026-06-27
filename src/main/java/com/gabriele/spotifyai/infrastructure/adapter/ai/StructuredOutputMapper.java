package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps AI structured JSON output to domain {@link PlaylistIntent}.
 *
 * <p>Acts as an anti-corruption layer between AI response format
 * and domain model. Validates all fields before constructing intent.
 */
@FullApplicationOnly
@Component
public class StructuredOutputMapper {

    /**
     * Maps JSON node to domain PlaylistIntent.
     *
     * @param json the AI response JSON
     * @return validated PlaylistIntent
     * @throws AiServiceException if required fields are missing or invalid
     */
    public PlaylistIntent mapToIntent(JsonNode json) {
        // TODO: map JSON fields to PlaylistIntent builder
        // Expected schema: { title, description, genres[], moods[], artists[],
        //                    yearRange: { start, end }, durationMinutes, maxTracks }
        try {
            return PlaylistIntent.builder()
                    .title(getTextOrThrow(json, "title"))
                    .description(getText(json, "description"))
                    .genres(getStringList(json, "genres"))
                    .moods(getStringList(json, "moods"))
                    .artists(getStringList(json, "artists"))
                    .yearRange(mapYearRange(json.get("yearRange")))
                    .durationConstraint(mapDuration(json))
                    .maxTracks(json.path("maxTracks").asInt(50))
                    .build();
        } catch (Exception e) {
            throw new AiServiceException("Failed to map AI response to PlaylistIntent", e);
        }
    }

    private String getTextOrThrow(JsonNode json, String field) {
        // TODO: throw AiServiceException if missing
        return json.path(field).asText();
    }

    private String getText(JsonNode json, String field) {
        return json.path(field).asText(null);
    }

    private List<String> getStringList(JsonNode json, String field) {
        // TODO: parse array node
        return List.of();
    }

    private YearRange mapYearRange(JsonNode node) {
        if (node == null || node.isMissingNode()) {
            return null;
        }
        // TODO: map start/end years
        return null;
    }

    private DurationConstraint mapDuration(JsonNode json) {
        int minutes = json.path("durationMinutes").asInt(0);
        if (minutes <= 0) {
            return null;
        }
        return new DurationConstraint(minutes);
    }
}
