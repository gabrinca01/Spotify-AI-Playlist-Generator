package com.gabriele.spotifyai.evaluation.dataset;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalCase;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalDataset;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalMemory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Loads and checks a retrieval dataset. Validation does not call an embedding provider.
 */
public final class RetrievalEvalDatasetLoader {

    public static final int MAX_TEXT_LENGTH = 500;
    public static final int V3_EXPECTED_CASES = 120;
    public static final int V3_MEMORIES_PER_CASE = 24;

    private static final Set<String> ALLOWED_SPLITS = Set.of("calibration", "validation", "test");
    private static final Set<String> NO_MATCH_CATEGORIES = Set.of("unrelated", "hard-negative");

    private final ObjectMapper objectMapper;

    public RetrievalEvalDatasetLoader() {
        this(new ObjectMapper());
    }

    public RetrievalEvalDatasetLoader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public RetrievalEvalDataset loadClasspath(String resourcePath) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                try (InputStream alt = RetrievalEvalDatasetLoader.class.getClassLoader().getResourceAsStream(resourcePath)) {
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

    public RetrievalEvalDataset load(InputStream in, String sourceLabel) {
        try {
            JsonNode root = objectMapper.readTree(in);
            RetrievalEvalDataset dataset = parse(root, sourceLabel);
            validate(dataset);
            return dataset;
        } catch (EvalDatasetException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new EvalDatasetException("Invalid JSON in dataset: " + sourceLabel, ex);
        }
    }

    public RetrievalEvalDataset loadPath(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            return load(in, path.toString());
        } catch (IOException ex) {
            throw new EvalDatasetException("Failed reading dataset file: " + path, ex);
        }
    }

    private RetrievalEvalDataset parse(JsonNode root, String sourceLabel) {
        if (root == null || !root.isObject()) {
            throw new EvalDatasetException("Dataset must be a JSON object: " + sourceLabel);
        }
        List<RetrievalEvalCase> cases = new ArrayList<>();
        JsonNode caseNodes = root.path("cases");
        if (!caseNodes.isArray()) {
            throw new EvalDatasetException("Dataset cases must be an array: " + sourceLabel);
        }
        for (JsonNode caseNode : caseNodes) {
            List<RetrievalEvalMemory> memories = new ArrayList<>();
            for (JsonNode memoryNode : caseNode.path("memories")) {
                memories.add(new RetrievalEvalMemory(
                        text(memoryNode, "id"),
                        text(memoryNode, "content"),
                        memoryNode.path("grade").asInt(-1),
                        text(memoryNode, "explanation")));
            }
            cases.add(new RetrievalEvalCase(
                    text(caseNode, "id"),
                    text(caseNode, "category"),
                    text(caseNode, "query"),
                    memories,
                    text(caseNode, "split")));
        }
        return new RetrievalEvalDataset(
                text(root, "name"),
                text(root, "version"),
                text(root, "description"),
                cases);
    }

    private static void validate(RetrievalEvalDataset dataset) {
        requireText(dataset.name(), "name");
        requireText(dataset.version(), "version");
        if (dataset.cases().isEmpty()) {
            throw new EvalDatasetException("Dataset has no cases");
        }
        Set<String> caseIds = new HashSet<>();
        boolean anySplit = dataset.cases().stream().anyMatch(evalCase -> evalCase.split() != null);
        boolean sawCalibration = false;
        boolean sawValidation = false;
        boolean sawTest = false;
        boolean anyTest = dataset.cases().stream().anyMatch(evalCase -> "test".equals(evalCase.split()));
        for (RetrievalEvalCase evalCase : dataset.cases()) {
            requireText(evalCase.id(), "case id");
            if (!caseIds.add(evalCase.id())) {
                throw new EvalDatasetException("Duplicate case id: " + evalCase.id());
            }
            requireText(evalCase.category(), "category for " + evalCase.id());
            requireBounded(evalCase.query(), "query for " + evalCase.id());
            if (anySplit) {
                if (!ALLOWED_SPLITS.contains(evalCase.split())) {
                    throw new EvalDatasetException(
                            "Case " + evalCase.id() + " must be calibration, validation or test");
                }
                if (evalCase.memories().size() < 20 || evalCase.memories().size() > 50) {
                    throw new EvalDatasetException("Case " + evalCase.id() + " must contain 20 to 50 memories");
                }
                if ("calibration".equals(evalCase.split())) {
                    sawCalibration = true;
                } else if ("validation".equals(evalCase.split())) {
                    sawValidation = true;
                } else {
                    sawTest = true;
                }
            }
            if (evalCase.memories().isEmpty()) {
                throw new EvalDatasetException("Case has no memories: " + evalCase.id());
            }
            Set<String> memoryIds = new HashSet<>();
            Set<String> contents = new HashSet<>();
            for (RetrievalEvalMemory memory : evalCase.memories()) {
                requireText(memory.id(), "memory id in " + evalCase.id());
                if (!memoryIds.add(memory.id())) {
                    throw new EvalDatasetException("Duplicate memory id in " + evalCase.id() + ": " + memory.id());
                }
                requireBounded(memory.content(), "content of " + memory.id());
                if (!contents.add(memory.content().toLowerCase(Locale.ROOT))) {
                    throw new EvalDatasetException("Duplicate memory text in " + evalCase.id());
                }
                if (memory.grade() < 0 || memory.grade() > 3) {
                    throw new EvalDatasetException("Grade for " + memory.id() + " must be from 0 to 3");
                }
                requireText(memory.explanation(), "explanation for " + memory.id());
            }
        }
        if ("v3".equalsIgnoreCase(dataset.version())) {
            for (RetrievalEvalCase evalCase : dataset.cases()) {
                String category = evalCase.category().toLowerCase(Locale.ROOT);
                if (NO_MATCH_CATEGORIES.contains(category) && evalCase.hasRelevantMemory()) {
                    throw new EvalDatasetException(
                            "No-match case " + evalCase.id() + " must have only grade-0 memories");
                }
                if (!NO_MATCH_CATEGORIES.contains(category) && !evalCase.hasRelevantMemory()) {
                    throw new EvalDatasetException(
                            "Positive case " + evalCase.id() + " must have at least one relevant memory");
                }
            }
        }
        if (anySplit && (!sawCalibration || !sawValidation)) {
            throw new EvalDatasetException("A split dataset needs both calibration and validation cases");
        }
        if (anyTest && !sawTest) {
            throw new EvalDatasetException("A dataset that uses the test split must include test cases");
        }
        if (anyTest && (!sawCalibration || !sawValidation || !sawTest)) {
            throw new EvalDatasetException(
                    "A three-way split dataset needs calibration, validation and test cases");
        }
        if ("v3".equalsIgnoreCase(dataset.version())) {
            validateV3(dataset, anyTest);
        }
    }

    private static void validateV3(RetrievalEvalDataset dataset, boolean anyTest) {
        if (!anyTest) {
            throw new EvalDatasetException("Dataset v3 must use calibration, validation and test splits");
        }
        if (dataset.cases().size() != V3_EXPECTED_CASES) {
            throw new EvalDatasetException(
                    "Dataset v3 must contain exactly " + V3_EXPECTED_CASES + " cases");
        }
        for (RetrievalEvalCase evalCase : dataset.cases()) {
            if (evalCase.memories().size() != V3_MEMORIES_PER_CASE) {
                throw new EvalDatasetException(
                        "Dataset v3 case " + evalCase.id() + " must contain exactly "
                                + V3_MEMORIES_PER_CASE + " memories");
            }
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private static void requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new EvalDatasetException("Missing " + label);
        }
    }

    private static void requireBounded(String value, String label) {
        requireText(value, label);
        if (value.length() > MAX_TEXT_LENGTH) {
            throw new EvalDatasetException(label + " exceeds " + MAX_TEXT_LENGTH + " characters");
        }
    }
}
