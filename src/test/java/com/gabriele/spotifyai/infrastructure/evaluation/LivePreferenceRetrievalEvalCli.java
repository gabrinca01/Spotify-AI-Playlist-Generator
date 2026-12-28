package com.gabriele.spotifyai.infrastructure.evaluation;

import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.RerankCandidate;
import com.gabriele.spotifyai.application.preference.RerankedMemory;
import com.gabriele.spotifyai.application.service.IndexPreferenceMemoryService;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.application.port.out.PreferenceMemorySearchPort;
import com.gabriele.spotifyai.evaluation.dataset.RetrievalEvalDatasetLoader;
import com.gabriele.spotifyai.evaluation.report.DistanceCalibrationJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.DistanceCalibrationMarkdownReportWriter;
import com.gabriele.spotifyai.evaluation.report.AbstentionExperimentJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.AbstentionExperimentMarkdownReportWriter;
import com.gabriele.spotifyai.evaluation.report.RerankComparisonJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.RerankComparisonMarkdownReportWriter;
import com.gabriele.spotifyai.evaluation.report.RetrievalJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.RetrievalMarkdownReportWriter;
import com.gabriele.spotifyai.evaluation.retrieval.AbstentionExperiment;
import com.gabriele.spotifyai.evaluation.retrieval.AbstentionExperimentReport;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceCalibrationReport;
import com.gabriele.spotifyai.evaluation.retrieval.DistanceThresholdCalibration;
import com.gabriele.spotifyai.evaluation.retrieval.RerankComparison;
import com.gabriele.spotifyai.evaluation.retrieval.RerankComparisonReport;
import com.gabriele.spotifyai.evaluation.retrieval.RerankScore;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalCaseResult;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalCase;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalDataset;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalMemory;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalReport;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalRunner;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievedMemory;
import com.gabriele.spotifyai.infrastructure.adapter.ai.LocalCrossEncoderRerankerAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.ai.OllamaPreferenceEmbeddingAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.ai.OpenAiPreferenceEmbeddingAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.PgVectorPreferenceMemoryIndexAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.PgVectorPreferenceMemorySearchAdapter;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.flywaydb.core.Flyway;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

import com.gabriele.spotifyai.shared.exception.PreferenceRerankException;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Opt-in semantic-quality evaluation. It calls the real embedding provider.
 *
 * <p>Not part of {@code mvn test}. It refuses to start unless
 * {@code PREFERENCE_RETRIEVAL_EVAL_ENABLED=true}. Ollama is selected with
 * {@code PREFERENCE_EMBEDDING_PROVIDER=ollama} and does not need an OpenAI key.
 * OpenAI still needs {@code OPENAI_EMBEDDING_API_KEY}. The database is a temporary
 * pgvector container. The only user row it writes is deleted before exit.
 *
 * <pre>
 *   mvn -Pretrieval-eval test-compile exec:java
 * </pre>
 */
public final class LivePreferenceRetrievalEvalCli {

    static final String DATASET = "eval/datasets/preference-retrieval-v1.json";
    static final String OPENAI_MODEL = "text-embedding-3-small";
    static final int OPENAI_DIMENSIONS = 1536;
    static final String OLLAMA_MODEL = "bge-m3";
    static final int OLLAMA_DIMENSIONS = 1024;

    private LivePreferenceRetrievalEvalCli() {
    }

    public static void main(String[] args) throws Exception {
        String provider = env("PREFERENCE_EMBEDDING_PROVIDER", "openai");
        boolean ollama = "ollama".equalsIgnoreCase(provider);
        String baseUrl = env("PREFERENCE_EMBEDDING_BASE_URL", "http://localhost:11434");
        Optional<String> blocked = unavailableReason(
                env("PREFERENCE_RETRIEVAL_EVAL_ENABLED", "false"),
                provider,
                env("OPENAI_EMBEDDING_API_KEY", ""),
                env("OPENAI_API_KEY", ""),
                baseUrl);
        if (blocked.isPresent()) {
            System.err.println("Preference retrieval quality evaluation could not run.");
            System.err.println(blocked.get());
            System.exit(2);
            return;
        }
        int configuredDimensions;
        try {
            configuredDimensions = Integer.parseInt(env(
                    "PREFERENCE_EMBEDDING_DIMENSIONS",
                    Integer.toString(ollama ? OLLAMA_DIMENSIONS : OPENAI_DIMENSIONS)));
        } catch (NumberFormatException ex) {
            System.err.println("Preference retrieval quality evaluation could not run.");
            System.err.println("PREFERENCE_EMBEDDING_DIMENSIONS must be a positive integer.");
            System.exit(2);
            return;
        }
        if (configuredDimensions < 1) {
            System.err.println("Preference retrieval quality evaluation could not run.");
            System.err.println("PREFERENCE_EMBEDDING_DIMENSIONS must be a positive integer.");
            System.exit(2);
            return;
        }
        String configuredModel = env(
                "PREFERENCE_EMBEDDING_MODEL", ollama ? OLLAMA_MODEL : OPENAI_MODEL);

        PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("pgvector/pgvector:0.8.7-pg16-bookworm")
                .withDatabaseName("spotify_ai_eval")
                .withUsername("eval")
                .withPassword("eval");
        try {
            postgres.start();
        } catch (RuntimeException ex) {
            System.err.println("Preference retrieval quality evaluation could not run.");
            System.err.println("Docker is required for the isolated evaluation database, and it did not start.");
            System.exit(2);
            return;
        }

        UserId evalUser = UserId.generate();
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        try {
            Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
            jdbc.update("""
                    INSERT INTO users (id, spotify_user_id, access_token, token_expires_at)
                    VALUES (?, ?, 'eval-not-a-spotify-token', now() + interval '1 hour')
                    """, evalUser.value().value(), "eval-retrieval-" + evalUser.value());

            PreferenceProperties properties = new PreferenceProperties();
            properties.getEmbedding().setEnabled(true);
            properties.getEmbedding().setProvider(ollama ? "ollama" : "openai");
            properties.getEmbedding().setModel(configuredModel);
            properties.getEmbedding().setDimensions(configuredDimensions);
            properties.getEmbedding().setBaseUrl(baseUrl);
            AtomicReference<String> observedModel = new AtomicReference<>(configuredModel);
            AtomicInteger observedDimensions = new AtomicInteger(configuredDimensions);
            PreferenceEmbeddingPort embeddings = observe(
                    embeddingPort(properties, ollama), observedModel, observedDimensions);
            JdbcEvalPreferenceMemoryRepository memories = new JdbcEvalPreferenceMemoryRepository(jdbc);
            IndexPreferenceMemoryService indexing = new IndexPreferenceMemoryService(
                    memories,
                    embeddings,
                    new PgVectorPreferenceMemoryIndexAdapter(jdbc),
                    new IndexingRetryPolicy(3, Duration.ofSeconds(30), Duration.ofMinutes(10)),
                    java.time.Clock.systemUTC());
            PreferenceMemorySearchPort vectors = new PgVectorPreferenceMemorySearchAdapter(jdbc);
            RetrievalEvalDataset dataset = new RetrievalEvalDatasetLoader().loadClasspath(
                    env("PREFERENCE_RETRIEVAL_EVAL_DATASET", DATASET));
            RetrievalEvalReport report = new RetrievalEvalRunner(
                    new CaseIsolatedRetrievalSubject(
                            evalUser,
                            memories,
                            indexing,
                            (query, limit) -> {
                                int bounded = Math.max(1, Math.min(
                                        limit == null ? RetrievalEvalRunner.PRIMARY_CUTOFF : limit,
                                        PgVectorPreferenceMemorySearchAdapter.INTERNAL_CANDIDATE_LIMIT));
                                return vectors.search(evalUser, embeddings.embed(query), bounded);
                            },
                            () -> countMemoriesOwnedByOtherUsers(jdbc, evalUser),
                            configuredModel,
                            configuredDimensions,
                            memories::countIndexedEmbeddings))
                    .run(dataset,
                            () -> ollama ? "ollama" : "openai",
                            observedModel::get,
                            observedDimensions::get,
                            true);
            Path directory = Path.of(env("RETRIEVAL_EVAL_REPORT_DIR", "target/eval-reports"));
            Path json = new RetrievalJsonReportWriter().write(report, directory);
            Path markdown = new RetrievalMarkdownReportWriter().write(report, directory);
            DistanceCalibrationReport calibration = DistanceThresholdCalibration.calibrate(
                    dataset, report.cases(), report.embeddingProvider(), report.embeddingModel(),
                    report.embeddingDimensions(), report.semanticVectors());
            Path calibrationJson = new DistanceCalibrationJsonReportWriter().write(calibration, directory);
            Path calibrationMarkdown = new DistanceCalibrationMarkdownReportWriter().write(calibration, directory);
            System.out.println("Preference retrieval evaluation finished.");
            System.out.println("Semantic vectors: " + report.semanticVectors());
            System.out.println("Completed: " + report.completed());
            System.out.println("JSON report: " + json.toAbsolutePath());
            System.out.println("Markdown report: " + markdown.toAbsolutePath());
            System.out.println("Calibration JSON: " + calibrationJson.toAbsolutePath());
            System.out.println("Calibration Markdown: " + calibrationMarkdown.toAbsolutePath());
            boolean rerankOk = true;
            Map<String, List<RerankScore>> rerankScores = Map.of();
            if (Boolean.parseBoolean(env("PREFERENCE_RERANK_ENABLED", "false"))) {
                RerankRun rerankRun = writeRerankComparison(dataset, report, directory);
                rerankOk = rerankRun.ok();
                rerankScores = rerankRun.scores();
            }
            if ("v3".equalsIgnoreCase(dataset.version())) {
                writeAbstentionExperiment(dataset, report, directory, rerankScores,
                        Boolean.parseBoolean(env("PREFERENCE_RERANK_ENABLED", "false")));
            }
            System.exit(report.completed() && rerankOk ? 0 : 1);
        } finally {
            try {
                jdbc.update("DELETE FROM users WHERE id = ? AND spotify_user_id = ?",
                        evalUser.value().value(), "eval-retrieval-" + evalUser.value());
            } catch (RuntimeException ignored) {
                // The container is discarded next. A missing table means setup never inserted a user.
            }
            if (postgres.isRunning()) {
                postgres.stop();
            }
        }
    }

    /**
     * @return why the real provider must not be called, or empty when the run may start
     */
    static Optional<String> unavailableReason(
            String enabled, String provider, String embeddingKey, String chatKey, String baseUrl) {
        if (!Boolean.parseBoolean(enabled)) {
            return Optional.of("Set PREFERENCE_RETRIEVAL_EVAL_ENABLED=true to opt in. "
                    + "Ordinary mvn test does not call the embedding provider.");
        }
        if (provider != null && provider.equalsIgnoreCase("ollama")) {
            if (baseUrl == null || !(baseUrl.startsWith("http://") || baseUrl.startsWith("https://"))) {
                return Optional.of("PREFERENCE_EMBEDDING_BASE_URL must be the local Ollama URL, "
                        + "such as http://localhost:11434.");
            }
            return Optional.empty();
        }
        if (provider != null && !provider.isBlank() && !provider.equalsIgnoreCase("openai")) {
            return Optional.of("PREFERENCE_EMBEDDING_PROVIDER must be ollama or openai.");
        }
        if (embeddingKey == null || embeddingKey.isBlank()) {
            return Optional.of("OPENAI_EMBEDDING_API_KEY is empty, so no embedding request can be sent.");
        }
        if (embeddingKey.equals(chatKey)) {
            return Optional.of("OPENAI_EMBEDDING_API_KEY must be an OpenAI key, separate from the chat key.");
        }
        return Optional.empty();
    }

    private static PreferenceEmbeddingPort embeddingPort(PreferenceProperties properties, boolean ollama) {
        if (ollama) {
            return new OllamaPreferenceEmbeddingAdapter(properties);
        }
        OpenAiApi api = new OpenAiApi("https://api.openai.com", env("OPENAI_EMBEDDING_API_KEY", ""));
        return new OpenAiPreferenceEmbeddingAdapter(new OpenAiEmbeddingModel(api), properties);
    }

    private static PreferenceEmbeddingPort observe(
            PreferenceEmbeddingPort delegate,
            AtomicReference<String> model,
            AtomicInteger dimensions) {
        return text -> {
            EmbeddingVector vector = delegate.embed(text);
            model.set(vector.model());
            dimensions.set(vector.dimensions());
            return vector;
        };
    }

    /**
     * Scores the retrieved candidates with the local cross-encoder and writes a
     * separate comparison. The baseline retrieval files are already on disk.
     */
    private static RerankRun writeRerankComparison(
            RetrievalEvalDataset dataset, RetrievalEvalReport report, Path directory) {
        PreferenceProperties properties = new PreferenceProperties();
        PreferenceProperties.Rerank settings = properties.getRerank();
        settings.setEnabled(true);
        settings.setBaseUrl(env("PREFERENCE_RERANK_BASE_URL", settings.getBaseUrl()));
        settings.setModel(env("PREFERENCE_RERANK_MODEL", settings.getModel()));
        settings.setBatchSize(Integer.parseInt(env("PREFERENCE_RERANK_BATCH_SIZE", "8")));
        settings.setTimeout(timeout(env("PREFERENCE_RERANK_TIMEOUT", "60s")));
        settings.setCandidateLimit(Integer.parseInt(env("PREFERENCE_RERANK_CANDIDATE_LIMIT", "24")));
        try {
            LocalCrossEncoderRerankerAdapter reranker = new LocalCrossEncoderRerankerAdapter(properties);
            Map<String, List<RerankScore>> scores = scoreRetrieved(dataset, report.cases(), reranker);
            RerankComparisonReport comparison = RerankComparison.compare(
                    report.cases(), scores, settings.getModel(), settings.getCandidateLimit(), true);
            Path json = new RerankComparisonJsonReportWriter().write(comparison, directory);
            Path markdown = new RerankComparisonMarkdownReportWriter().write(comparison, directory);
            System.out.println("Rerank JSON: " + json.toAbsolutePath());
            System.out.println("Rerank Markdown: " + markdown.toAbsolutePath());
            System.out.println("Rerank candidate sets match: " + comparison.candidateSetsMatch());
            return new RerankRun(comparison.candidateSetsMatch(), scores);
        } catch (PreferenceRerankException ex) {
            System.out.println("Rerank comparison was not written. " + ex.getErrorCode());
            return new RerankRun(false, Map.of());
        } catch (RuntimeException | java.io.IOException ex) {
            System.out.println("Rerank comparison was not written.");
            return new RerankRun(false, Map.of());
        }
    }

    private static void writeAbstentionExperiment(
            RetrievalEvalDataset dataset,
            RetrievalEvalReport report,
            Path directory,
            Map<String, List<RerankScore>> rerankScores,
            boolean rerankerMeasured) {
        try {
            String resource = env("PREFERENCE_RETRIEVAL_EVAL_DATASET", DATASET);
            String checksum = AbstentionExperiment.checksumClasspath(resource);
            AbstentionExperimentReport experiment = AbstentionExperiment.run(
                    dataset,
                    report.cases(),
                    rerankScores,
                    report.embeddingProvider(),
                    report.embeddingModel(),
                    report.embeddingDimensions(),
                    env("PREFERENCE_RERANK_MODEL", "bge-reranker-v2-m3"),
                    rerankerMeasured && !rerankScores.isEmpty(),
                    checksum);
            Path json = new AbstentionExperimentJsonReportWriter().write(experiment, directory);
            Path markdown = new AbstentionExperimentMarkdownReportWriter().write(experiment, directory);
            Path milestoneDir = Path.of("eval/reports");
            Path milestoneJson = new AbstentionExperimentJsonReportWriter().write(experiment, milestoneDir);
            Path milestoneMarkdown = new AbstentionExperimentMarkdownReportWriter().write(experiment, milestoneDir);
            System.out.println("Abstention JSON: " + json.toAbsolutePath());
            System.out.println("Abstention Markdown: " + markdown.toAbsolutePath());
            System.out.println("Milestone JSON: " + milestoneJson.toAbsolutePath());
            System.out.println("Milestone Markdown: " + milestoneMarkdown.toAbsolutePath());
        } catch (RuntimeException | java.io.IOException ex) {
            System.out.println("Abstention experiment was not written.");
        }
    }

    private record RerankRun(boolean ok, Map<String, List<RerankScore>> scores) {
    }

    private static Map<String, List<RerankScore>> scoreRetrieved(
            RetrievalEvalDataset dataset,
            List<RetrievalCaseResult> results,
            LocalCrossEncoderRerankerAdapter reranker) {
        Map<String, Map<String, String>> content = new HashMap<>();
        for (RetrievalEvalCase evalCase : dataset.cases()) {
            Map<String, String> texts = new HashMap<>();
            for (RetrievalEvalMemory memory : evalCase.memories()) {
                texts.put(memory.id(), memory.content());
            }
            content.put(evalCase.id(), texts);
        }
        Map<String, List<RerankScore>> scores = new HashMap<>();
        for (RetrievalCaseResult result : results) {
            if (result.error() != null) {
                continue;
            }
            Map<String, String> texts = content.get(result.caseId());
            List<RerankCandidate> candidates = new ArrayList<>();
            for (RetrievedMemory memory : result.retrieved()) {
                String text = texts == null ? null : texts.get(memory.memoryId());
                if (text == null || text.isBlank()) {
                    throw new IllegalStateException("Retrieved memory is not in the evaluation case");
                }
                candidates.add(new RerankCandidate(memory.memoryId(), text, memory.rank()));
            }
            List<RerankedMemory> reranked = reranker.rerank(result.query(), candidates);
            List<RerankScore> scored = new ArrayList<>();
            for (RerankedMemory memory : reranked) {
                scored.add(new RerankScore(memory.memoryId(), memory.score()));
            }
            scores.put(result.caseId(), scored);
        }
        return scores;
    }

    private static Duration timeout(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase();
        if (value.endsWith("ms")) {
            return Duration.ofMillis(Long.parseLong(value.substring(0, value.length() - 2).trim()));
        }
        if (value.endsWith("s")) {
            return Duration.ofSeconds(Long.parseLong(value.substring(0, value.length() - 1).trim()));
        }
        if (value.endsWith("m")) {
            return Duration.ofMinutes(Long.parseLong(value.substring(0, value.length() - 1).trim()));
        }
        return Duration.ofSeconds(Long.parseLong(value));
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static long countMemoriesOwnedByOtherUsers(JdbcTemplate jdbc, UserId evalUser) {
        Long owned = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memories WHERE user_id <> ?",
                Long.class, evalUser.value().value());
        return owned == null ? 0L : owned;
    }
}
