package com.gabriele.spotifyai.infrastructure.adapter.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.gabriele.spotifyai.domain.playlist.PlaylistIntent;
import com.gabriele.spotifyai.domain.service.IntentNormalizer;
import com.gabriele.spotifyai.domain.shared.DurationConstraint;
import com.gabriele.spotifyai.domain.shared.YearRange;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import com.gabriele.spotifyai.shared.exception.AiServiceException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Maps AI structured JSON output to domain {@link PlaylistIntent}.
 *
 * <p>Accepts both the legacy flat schema and schema version 2. The model is not
 * trusted: values are normalized and validated before they become domain data.
 */
@FullApplicationOnly
@Component
public class StructuredOutputMapper {

    private static final int DEFAULT_MAX_TRACKS = 10;
    private static final int MAX_TRACKS_CAP = 30;
    private static final Set<String> DURATION_MODES = Set.of("exact", "approximate", "maximum");
    private static final Set<String> ENERGY_LEVELS = Set.of("low", "moderate", "high");
    private static final Set<String> ENERGY_PROGRESSIONS = Set.of(
            "consistent", "gradually_increasing", "gradually_decreasing", "dynamic");
    private static final Set<String> POPULARITY = Set.of(
            "mainstream", "less_mainstream", "balanced", "discovery");
    private static final Set<String> INSTRUMENTAL = Set.of("prefer", "avoid", "require");

    /**
     * Maps JSON node to domain PlaylistIntent.
     */
    public PlaylistIntent mapToIntent(JsonNode json) {
        if (json == null || json.isMissingNode() || json.isNull()) {
            throw new AiServiceException("AI response JSON is empty");
        }
        try {
            JsonNode playlist = objectOrSelf(json, "playlist");
            JsonNode musical = objectOrSelf(json, "musicalIdentity");
            JsonNode mood = json.path("mood");
            JsonNode discovery = json.path("discovery");
            JsonNode constraints = json.path("constraints");
            JsonNode sequencing = json.path("sequencing");
            JsonNode size = json.path("size");

            List<String> requiredArtists = firstList(musical, json, "requiredArtists", "artists.required");
            List<String> preferredArtists = firstList(musical, json, "preferredArtists", "artists.preferred");
            List<String> excludedArtists = firstList(musical, json, "excludedArtists", "artists.excluded");
            List<String> legacyArtists = getStringList(json, "artists");
            if (legacyArtists.isEmpty()) {
                legacyArtists = getStringList(musical, "artists");
            }

            int maxTracks = clampMaxTracks(firstInt(
                    size, json, playlist, "maxTracks", "exactTrackCount", "trackCount"));
            Integer minTracks = positiveOrNull(firstInt(size, json, constraints, "minTracks"));
            boolean exact = json.path("exactTrackCount").asBoolean(false)
                    || size.path("exact").asBoolean(false)
                    || "exact".equalsIgnoreCase(text(size, "trackCountMode"));

            Integer durationMinutes = positiveOrNull(firstInt(
                    playlist, json, size, "durationMinutes", "targetDurationMinutes"));
            PlaylistIntent intent = PlaylistIntent.builder()
                    .schemaVersion(json.path("schemaVersion").asInt(PlaylistIntent.SCHEMA_VERSION))
                    .title(firstText(playlist, json, "title"))
                    .description(blankToNull(firstText(playlist, json, "description")))
                    .concept(blankToNull(firstText(playlist, json, "concept")))
                    .occasion(blankToNull(firstText(playlist, json, "occasion")))
                    .genres(merge(getStringList(json, "genres"), getStringList(musical, "genres")))
                    .moods(merge(getStringList(json, "moods"), moodList(mood)))
                    .artists(legacyArtists)
                    .requiredArtists(requiredArtists)
                    .preferredArtists(preferredArtists)
                    .excludedArtists(excludedArtists)
                    .requiredTracks(merge(getStringList(json, "requiredTracks"), nestedList(musical, "tracks", "required")))
                    .excludedTracks(merge(getStringList(json, "excludedTracks"), nestedList(musical, "tracks", "excluded")))
                    .inspirationTracks(merge(
                            getStringList(json, "inspirationTracks"), nestedList(musical, "tracks", "inspiration")))
                    .albums(merge(getStringList(json, "albums"), getStringList(musical, "albums")))
                    .yearRange(mapYearRange(firstNode(json, musical, "yearRange", "releasePeriod")))
                    .durationConstraint(durationMinutes == null ? null : new DurationConstraint(durationMinutes))
                    .durationMode(normalizeEnum(firstText(json, size, "durationMode"), DURATION_MODES))
                    .maxTracks(maxTracks)
                    .minTracks(minTracks)
                    .exactTrackCount(exact)
                    .maxTrackDurationMinutes(positiveOrNull(firstInt(constraints, json, "maxTrackDurationMinutes")))
                    .energy(normalizeEnum(firstText(mood, json, "energy"), ENERGY_LEVELS))
                    .energyProgression(normalizeEnum(
                            firstText(sequencing, json, "energyProgression"), ENERGY_PROGRESSIONS))
                    .popularityPreference(normalizeEnum(
                            firstText(discovery, json, "popularityPreference"), POPULARITY))
                    .avoidExplicit(readAvoidExplicit(json, constraints))
                    .instrumentalPreference(normalizeEnum(
                            firstText(constraints, json, "instrumentalPreference", "instrumental"), INSTRUMENTAL))
                    .excludedVersions(merge(
                            getStringList(json, "excludedVersions"), getStringList(constraints, "excludedContent")))
                    .preferredVersions(getStringList(json, "preferredVersions"))
                    .languages(merge(getStringList(json, "languages"), getStringList(musical, "languages")))
                    .maxTracksPerArtist(positiveOrNull(firstInt(constraints, json, "maxTracksPerArtist")))
                    .minTracksPerRequiredArtist(positiveOrNull(
                            firstInt(constraints, json, "minTracksPerRequiredArtist")))
                    .avoidConsecutiveSameArtist(readBoolean(sequencing, json, "avoidConsecutiveSameArtist"))
                    .startWith(blankToNull(firstText(sequencing, json, "startWith")))
                    .endWith(blankToNull(firstText(sequencing, json, "endWith")))
                    .sequencingNotes(blankToNull(firstText(sequencing, json, "sequencingNotes", "notes")))
                    .hardConstraints(getStringList(json, "hardConstraints"))
                    .softPreferences(getStringList(json, "softPreferences"))
                    .inferredNotes(getStringList(json, "inferredNotes"))
                    .ambiguities(getStringList(json, "ambiguities"))
                    .unsupportedCriteria(getStringList(json, "unsupportedCriteria"))
                    .clarificationNeeded(json.path("clarificationNeeded").asBoolean(false))
                    .clarificationQuestion(blankToNull(getText(json, "clarificationQuestion")))
                    .build();
            return IntentNormalizer.normalize(intent);
        } catch (AiServiceException ex) {
            throw ex;
        } catch (IllegalArgumentException ex) {
            throw new AiServiceException(ex.getMessage(), ex);
        } catch (Exception e) {
            throw new AiServiceException("Failed to map AI response to PlaylistIntent", e);
        }
    }

    private static JsonNode objectOrSelf(JsonNode json, String field) {
        JsonNode node = json.path(field);
        return node.isObject() ? node : json;
    }

    private String firstText(JsonNode primary, JsonNode secondary, String... fields) {
        for (String field : fields) {
            String value = blankToNull(getText(primary, field));
            if (value != null) {
                return value;
            }
            value = blankToNull(getText(secondary, field));
            if (value != null) {
                return value;
            }
        }
        return "";
    }

    private String getText(JsonNode json, String field) {
        if (json == null || json.isMissingNode() || json.isNull()) {
            return null;
        }
        JsonNode node = json.path(field);
        if (node.isMissingNode() || node.isNull() || node.isContainerNode()) {
            return null;
        }
        String value = node.asText(null);
        return value == null ? null : value.trim();
    }

    private String text(JsonNode json, String field) {
        String value = getText(json, field);
        return value == null ? "" : value;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private List<String> firstList(JsonNode musical, JsonNode json, String flat, String nestedPath) {
        List<String> nested = List.of();
        if (nestedPath.contains(".")) {
            String[] parts = nestedPath.split("\\.");
            nested = nestedList(musical, parts[0], parts[1]);
            if (nested.isEmpty()) {
                nested = nestedList(json, parts[0], parts[1]);
            }
        }
        return merge(getStringList(json, flat), getStringList(musical, flat), nested);
    }

    private List<String> nestedList(JsonNode parent, String objectField, String childField) {
        if (parent == null) {
            return List.of();
        }
        return getStringList(parent.path(objectField), childField);
    }

    private List<String> moodList(JsonNode mood) {
        if (mood == null || mood.isMissingNode() || mood.isNull()) {
            return List.of();
        }
        if (mood.isArray()) {
            return getStringList(mood);
        }
        return merge(getStringList(mood, "primary"), getStringList(mood, "secondary"), getStringList(mood, "moods"));
    }

    private List<String> getStringList(JsonNode json, String field) {
        if (json == null || json.isMissingNode() || json.isNull()) {
            return List.of();
        }
        return getStringList(json.path(field));
    }

    private List<String> getStringList(JsonNode node) {
        if (node == null || !node.isArray()) {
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

    @SafeVarargs
    private final List<String> merge(List<String>... lists) {
        List<String> values = new ArrayList<>();
        for (List<String> list : lists) {
            if (list != null) {
                values.addAll(list);
            }
        }
        return List.copyOf(values);
    }

    private JsonNode firstNode(JsonNode json, JsonNode musical, String... fields) {
        for (String field : fields) {
            JsonNode node = json.get(field);
            if (node != null && !node.isNull() && !node.isMissingNode()) {
                return node;
            }
            node = musical.get(field);
            if (node != null && !node.isNull() && !node.isMissingNode()) {
                return node;
            }
        }
        return null;
    }

    private YearRange mapYearRange(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        int start = node.path("start").asInt(node.path("startYear").asInt(node.path("from").asInt(0)));
        int end = node.path("end").asInt(node.path("endYear").asInt(node.path("to").asInt(0)));
        if (start <= 0 && end <= 0) {
            return null;
        }
        if (start <= 0) {
            start = end;
        }
        if (end <= 0) {
            end = start;
        }
        return new YearRange(start, end);
    }

    private int firstInt(JsonNode a, JsonNode b, JsonNode c, String... fields) {
        for (String field : fields) {
            Integer value = intOrNull(a, field);
            if (value != null) {
                return value;
            }
            value = intOrNull(b, field);
            if (value != null) {
                return value;
            }
            value = intOrNull(c, field);
            if (value != null) {
                return value;
            }
        }
        return 0;
    }

    private int firstInt(JsonNode a, JsonNode b, String field) {
        return firstInt(a, b, b, field);
    }

    private Integer intOrNull(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull() || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value.isNumber()) {
            return value.asInt();
        }
        if (value.isTextual()) {
            try {
                return Integer.parseInt(value.asText().trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Integer positiveOrNull(int value) {
        return value > 0 ? value : null;
    }

    private int clampMaxTracks(int maxTracks) {
        if (maxTracks <= 0) {
            return DEFAULT_MAX_TRACKS;
        }
        return Math.min(maxTracks, MAX_TRACKS_CAP);
    }

    private String normalizeEnum(String raw, Set<String> allowed) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        if (!allowed.contains(value)) {
            throw new AiServiceException("Unknown intent value: " + raw);
        }
        return value;
    }

    private Boolean readAvoidExplicit(JsonNode json, JsonNode constraints) {
        if (json.has("avoidExplicit")) {
            return json.path("avoidExplicit").asBoolean();
        }
        String explicit = firstText(constraints, json, "explicitContent", "explicit");
        if (explicit.isBlank()) {
            return null;
        }
        String value = explicit.toLowerCase(Locale.ROOT);
        if (value.equals("avoid") || value.equals("clean") || value.equals("no")) {
            return true;
        }
        if (value.equals("allow") || value.equals("any")) {
            return false;
        }
        throw new AiServiceException("Unknown explicit-content value: " + explicit);
    }

    private Boolean readBoolean(JsonNode primary, JsonNode secondary, String field) {
        if (primary != null && primary.has(field) && !primary.get(field).isNull()) {
            return primary.path(field).asBoolean();
        }
        if (secondary != null && secondary.has(field) && !secondary.get(field).isNull()) {
            return secondary.path(field).asBoolean();
        }
        return null;
    }
}
