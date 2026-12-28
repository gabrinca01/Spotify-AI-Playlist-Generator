package com.gabriele.spotifyai.evaluation.dataset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.evaluation.model.EvalCase;
import com.gabriele.spotifyai.evaluation.model.EvalCaseCategory;
import com.gabriele.spotifyai.evaluation.model.EvalDataset;
import com.gabriele.spotifyai.evaluation.model.EvalDifficulty;
import com.gabriele.spotifyai.evaluation.model.EvalTaskType;
import com.gabriele.spotifyai.evaluation.model.ExpectedBehavior;
import com.gabriele.spotifyai.evaluation.model.IntentFieldExpectation;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Loads versioned evaluation datasets from classpath or filesystem JSON.
 *
 * <p><strong>Why JSON files?</strong> Easy to diff in Git, edit without recompiling, and
 * review in PRs. Schema is validated in code ({@link EvalDatasetValidator}), not only by hope.
 */
public final class EvalDatasetLoader {

    private final ObjectMapper objectMapper;
    private final EvalDatasetValidator validator;

    public EvalDatasetLoader() {
        this(new ObjectMapper(), new EvalDatasetValidator());
    }

    public EvalDatasetLoader(ObjectMapper objectMapper, EvalDatasetValidator validator) {
        this.objectMapper = objectMapper;
        this.validator = validator;
    }

    public EvalDataset loadClasspath(String resourcePath) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                // fallback to classloader of this class (useful in some test runners)
                try (InputStream alt = EvalDatasetLoader.class.getClassLoader().getResourceAsStream(resourcePath)) {
                    if (alt == null) {
                        throw new EvalDatasetException("Classpath resource not found: " + resourcePath);
                    }
                    return load(alt, resourcePath);
                }
            }
            return load(in, resourcePath);
        } catch (IOException ex) {
            throw new EvalDatasetException("Failed reading classpath dataset: " + resourcePath, ex);
        }
    }

    public EvalDataset loadPath(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            return load(in, path.toString());
        } catch (IOException ex) {
            throw new EvalDatasetException("Failed reading dataset file: " + path, ex);
        }
    }

    public EvalDataset load(InputStream in, String sourceLabel) {
        try {
            JsonNode root = objectMapper.readTree(in);
            EvalDataset dataset = parseDataset(root, sourceLabel);
            validator.validate(dataset);
            return dataset;
        } catch (EvalDatasetException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new EvalDatasetException("Invalid JSON in dataset: " + sourceLabel, ex);
        }
    }

    private EvalDataset parseDataset(JsonNode root, String sourceLabel) {
        require(root, "name", sourceLabel);
        require(root, "version", sourceLabel);
        require(root, "task", sourceLabel);
        require(root, "cases", sourceLabel);
        EvalTaskType task = EvalTaskType.valueOf(root.path("task").asText().trim().toUpperCase(Locale.ROOT));
        List<EvalCase> cases = new ArrayList<>();
        for (JsonNode caseNode : root.path("cases")) {
            cases.add(parseCase(caseNode, task, sourceLabel));
        }
        return new EvalDataset(
                root.path("name").asText(),
                root.path("version").asText(),
                task,
                textOrNull(root, "description"),
                cases);
    }

    private EvalCase parseCase(JsonNode node, EvalTaskType datasetTask, String sourceLabel) {
        String id = requireText(node, "id", sourceLabel);
        EvalTaskType task = node.hasNonNull("task")
                ? EvalTaskType.valueOf(node.path("task").asText().trim().toUpperCase(Locale.ROOT))
                : datasetTask;
        EvalCaseCategory category = EvalCaseCategory.valueOf(
                requireText(node, "category", id).trim().toUpperCase(Locale.ROOT));
        EvalDifficulty difficulty = EvalDifficulty.valueOf(
                requireText(node, "difficulty", id).trim().toUpperCase(Locale.ROOT));
        ExpectedBehavior behavior = ExpectedBehavior.valueOf(
                requireText(node, "expectedBehavior", id).trim().toUpperCase(Locale.ROOT));
        JsonNode input = node.path("input");
        String prompt = input.path("prompt").asText(null);
        if (prompt == null && node.has("prompt")) {
            prompt = node.path("prompt").asText();
        }
        if (prompt == null) {
            // allow empty string for EDGE empty-input cases via explicit ""
            if (input.has("prompt")) {
                prompt = input.path("prompt").asText("");
            } else {
                throw new EvalDatasetException("Case " + id + " missing input.prompt");
            }
        }
        return new EvalCase(
                id,
                task,
                category,
                difficulty,
                readStringList(node.get("tags")),
                prompt,
                behavior,
                parseExpectation(node.get("expected")),
                parseExpectation(node.get("mustNotInvent")),
                parseExpectation(node.get("forbidden")),
                readStringList(node.get("graders")));
    }

    private IntentFieldExpectation parseExpectation(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        Integer yearStart = null;
        Integer yearEnd = null;
        JsonNode yearRange = node.get("yearRange");
        if (yearRange != null && !yearRange.isNull()) {
            if (yearRange.has("startYear")) {
                yearStart = yearRange.path("startYear").asInt();
            } else if (yearRange.has("start")) {
                yearStart = yearRange.path("start").asInt();
            }
            if (yearRange.has("endYear")) {
                yearEnd = yearRange.path("endYear").asInt();
            } else if (yearRange.has("end")) {
                yearEnd = yearRange.path("end").asInt();
            }
        }
        return IntentFieldExpectation.builder()
                .title(textOrNull(node, "title"))
                .description(textOrNull(node, "description"))
                .genres(readStringList(node.get("genres")))
                .moods(readStringList(node.get("moods")))
                .artists(readStringList(node.get("artists")))
                .yearStart(yearStart)
                .yearEnd(yearEnd)
                .durationMinutes(node.hasNonNull("durationMinutes") ? node.path("durationMinutes").asInt() : null)
                .maxTracks(node.hasNonNull("maxTracks") ? node.path("maxTracks").asInt() : null)
                .requireExactListOrder(node.path("requireExactListOrder").asBoolean(false))
                .requiredArtists(readStringList(node.get("requiredArtists")))
                .excludedArtists(readStringList(node.get("excludedArtists")))
                .requiredTracks(readStringList(node.get("requiredTracks")))
                .excludedTracks(readStringList(node.get("excludedTracks")))
                .inspirationTracks(readStringList(node.get("inspirationTracks")))
                .exactTrackCount(node.has("exactTrackCount") && !node.get("exactTrackCount").isNull()
                        ? node.path("exactTrackCount").asBoolean() : null)
                .minTracks(node.hasNonNull("minTracks") ? node.path("minTracks").asInt() : null)
                .maxTracksPerArtist(node.hasNonNull("maxTracksPerArtist")
                        ? node.path("maxTracksPerArtist").asInt() : null)
                .avoidExplicit(node.has("avoidExplicit") && !node.get("avoidExplicit").isNull()
                        ? node.path("avoidExplicit").asBoolean() : null)
                .clarificationNeeded(node.has("clarificationNeeded") && !node.get("clarificationNeeded").isNull()
                        ? node.path("clarificationNeeded").asBoolean() : null)
                .popularityPreference(textOrNull(node, "popularityPreference"))
                .energy(textOrNull(node, "energy"))
                .energyProgression(textOrNull(node, "energyProgression"))
                .build();
    }

    private static List<String> readStringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        Iterator<JsonNode> it = node.elements();
        while (it.hasNext()) {
            String text = it.next().asText(null);
            if (text != null && !text.isBlank()) {
                values.add(text.trim());
            }
        }
        return List.copyOf(values);
    }

    private static void require(JsonNode root, String field, String label) {
        if (!root.has(field) || root.get(field).isNull()) {
            throw new EvalDatasetException("Dataset " + label + " missing field '" + field + "'");
        }
    }

    private static String requireText(JsonNode node, String field, String label) {
        String value = node.path(field).asText(null);
        if (value == null || value.isBlank()) {
            throw new EvalDatasetException("Case/dataset " + label + " missing '" + field + "'");
        }
        return value;
    }

    private static String textOrNull(JsonNode node, String field) {
        if (!node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String value = node.path(field).asText(null);
        return value == null || value.isBlank() ? null : value;
    }
}
