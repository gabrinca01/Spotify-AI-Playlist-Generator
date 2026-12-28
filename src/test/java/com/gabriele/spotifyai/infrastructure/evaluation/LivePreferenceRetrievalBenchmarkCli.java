package com.gabriele.spotifyai.infrastructure.evaluation;

import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalResult;
import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRerankerPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemorySearchPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.RerankCandidate;
import com.gabriele.spotifyai.application.preference.RerankedMemory;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings.FallbackPolicy;
import com.gabriele.spotifyai.application.preference.RetrievalStrategyId;
import com.gabriele.spotifyai.application.service.IndexPreferenceMemoryService;
import com.gabriele.spotifyai.application.service.SearchPreferenceMemoriesService;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.evaluation.report.RetrievalBenchmarkJsonReportWriter;
import com.gabriele.spotifyai.evaluation.report.RetrievalBenchmarkMarkdownReportWriter;
import com.gabriele.spotifyai.evaluation.retrieval.LatencyStats;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalBenchmarkReport;
import com.gabriele.spotifyai.infrastructure.adapter.ai.LocalCrossEncoderRerankerAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.ai.OllamaPreferenceEmbeddingAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.PgVectorPreferenceMemoryIndexAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.PgVectorPreferenceMemorySearchAdapter;
import com.gabriele.spotifyai.infrastructure.config.properties.PreferenceProperties;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Opt-in end-to-end retrieval latency benchmark. Not part of {@code mvn test}.
 *
 * <pre>
 *   PREFERENCE_RETRIEVAL_BENCHMARK_ENABLED=true ^
 *   PREFERENCE_EMBEDDING_PROVIDER=ollama ^
 *   PREFERENCE_RERANK_ENABLED=true ^
 *   mvn -Pretrieval-benchmark test-compile exec:java
 * </pre>
 */
public final class LivePreferenceRetrievalBenchmarkCli {

    private static final List<String> SEED_MEMORIES = List.of(
            "I prefer energetic electronic music when I work out.",
            "I like quiet acoustic guitar for late-night reading.",
            "I want instrumental jazz without vocals for focus.",
            "I enjoy upbeat indie pop for morning commuting.",
            "I prefer ambient soundscapes for meditation.",
            "I like classic rock guitar solos when cooking.",
            "I want soft piano ballads when I am tired.",
            "I enjoy danceable funk for weekend cleaning.");

    private static final List<String> QUERIES = List.of(
            "energetic workout music",
            "quiet music for reading",
            "instrumental focus jazz",
            "upbeat morning commute",
            "calm meditation sounds");

    private LivePreferenceRetrievalBenchmarkCli() {
    }

    public static void main(String[] args) throws Exception {
        Optional<String> blocked = unavailableReason(
                env("PREFERENCE_RETRIEVAL_BENCHMARK_ENABLED", "false"),
                env("PREFERENCE_EMBEDDING_PROVIDER", "ollama"),
                env("PREFERENCE_EMBEDDING_BASE_URL", "http://localhost:11434"));
        if (blocked.isPresent()) {
            System.err.println("Preference retrieval benchmark could not run.");
            System.err.println(blocked.get());
            System.exit(2);
            return;
        }

        boolean rerankEnabled = Boolean.parseBoolean(env("PREFERENCE_RERANK_ENABLED", "false"));
        String baseUrl = env("PREFERENCE_EMBEDDING_BASE_URL", "http://localhost:11434");
        String model = env("PREFERENCE_EMBEDDING_MODEL", "bge-m3");
        int dimensions = Integer.parseInt(env("PREFERENCE_EMBEDDING_DIMENSIONS", "1024"));
        int warmup = parsePositive(env("PREFERENCE_RETRIEVAL_BENCHMARK_WARMUP", "5"), 5);
        int sequential = parsePositive(env("PREFERENCE_RETRIEVAL_BENCHMARK_SEQUENTIAL", "100"), 100);
        int concurrencyRequests = parsePositive(env("PREFERENCE_RETRIEVAL_BENCHMARK_CONCURRENCY_REQUESTS", "100"), 100);

        PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("pgvector/pgvector:0.8.7-pg16-bookworm")
                .withDatabaseName("spotify_ai_bench")
                .withUsername("bench")
                .withPassword("bench");
        try {
            postgres.start();
        } catch (RuntimeException ex) {
            System.err.println("Preference retrieval benchmark could not run.");
            System.err.println("Docker is required for the isolated benchmark database.");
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
                    VALUES (?, ?, 'bench-not-a-spotify-token', now() + interval '1 hour')
                    """, evalUser.value().value(), "eval-bench-" + evalUser.value());
            String postgresVersion = jdbc.queryForObject("select version()", String.class);

            PreferenceProperties properties = new PreferenceProperties();
            properties.getEmbedding().setEnabled(true);
            properties.getEmbedding().setProvider("ollama");
            properties.getEmbedding().setModel(model);
            properties.getEmbedding().setDimensions(dimensions);
            properties.getEmbedding().setBaseUrl(baseUrl);
            properties.getEmbedding().setTimeout(Duration.ofSeconds(30));
            properties.getEmbedding().setMaxAttempts(1);
            properties.getRerank().setEnabled(rerankEnabled);
            properties.getRerank().setBaseUrl(env("PREFERENCE_RERANK_BASE_URL", "http://127.0.0.1:11435"));
            properties.getRerank().setModel(env("PREFERENCE_RERANK_MODEL", "bge-reranker-v2-m3"));
            properties.getRerank().setTimeout(Duration.ofSeconds(60));
            properties.getRerank().setMaxAttempts(1);

            PreferenceEmbeddingPort embeddings = new OllamaPreferenceEmbeddingAdapter(properties);
            Optional<PreferenceMemoryRerankerPort> reranker = rerankEnabled
                    ? Optional.of(new LocalCrossEncoderRerankerAdapter(properties))
                    : Optional.empty();

            EmbeddingVector probe = embeddings.embed("benchmark adapter probe");
            if (probe.dimensions() != dimensions) {
                throw new IllegalStateException("Live embedding adapter returned " + probe.dimensions()
                        + " dimensions, expected " + dimensions);
            }
            StringBuilder notes = new StringBuilder();
            notes.append("Live benchmark against local Ollama")
                    .append(rerankEnabled ? " and llama.cpp reranker" : " (reranker disabled)")
                    .append(". Seed memories are synthetic user preference text only.")
                    .append(" Spotify catalogue data is never embedded. ")
                    .append("Warm-up requests=").append(warmup)
                    .append(" were discarded. Sequential measured requests=").append(sequential)
                    .append(". Concurrency measured requests per level=").append(concurrencyRequests)
                    .append(". Adapter probe dimensions=").append(probe.dimensions()).append(". ");

            if (reranker.isPresent()) {
                List<RerankedMemory> ranked = reranker.get().rerank(
                        "energetic workout music",
                        List.of(
                                new RerankCandidate("workout", SEED_MEMORIES.get(0), 1),
                                new RerankCandidate("reading", SEED_MEMORIES.get(1), 2)));
                notes.append("Reranker sanity scores: workout=")
                        .append(ranked.get(0).score())
                        .append(" reading=")
                        .append(ranked.get(1).score())
                        .append(". Scores are raw logits, not probabilities. ");
                if (!(ranked.get(0).score() > ranked.get(1).score())) {
                    notes.append("WARNING: relevant candidate did not outrank the distractor. ");
                }
            }

            JdbcEvalPreferenceMemoryRepository memories = new JdbcEvalPreferenceMemoryRepository(jdbc);
            IndexPreferenceMemoryService indexing = new IndexPreferenceMemoryService(
                    memories,
                    embeddings,
                    new PgVectorPreferenceMemoryIndexAdapter(jdbc),
                    new IndexingRetryPolicy(3, Duration.ofSeconds(30), Duration.ofMinutes(10)),
                    java.time.Clock.systemUTC());
            PreferenceMemorySearchPort vectors = new PgVectorPreferenceMemorySearchAdapter(jdbc);

            for (String content : SEED_MEMORIES) {
                PreferenceMemory memory = PreferenceMemory.confirmedFromOnboarding(evalUser, content);
                memories.insertAll(List.of(memory));
                indexing.index(memory.getId());
            }

            List<RetrievalBenchmarkReport.ConfigurationResult> configurations = new ArrayList<>();
            configurations.add(runConfiguration(
                    "A-embedding-only",
                    RetrievalRuntimeSettings.embeddingOnly(null),
                    Optional.empty(),
                    evalUser,
                    embeddings,
                    vectors,
                    24,
                    warmup,
                    sequential));

            RetrievalRuntimeSettings rankingOnly = null;
            if (rerankEnabled && reranker.isPresent()) {
                for (int candidateLimit : List.of(5, 10, 24)) {
                    RetrievalRuntimeSettings settings = rankingSettings(candidateLimit);
                    configurations.add(runConfiguration(
                            "B-embedding-rerank-all-" + candidateLimit,
                            settings,
                            reranker,
                            evalUser,
                            embeddings,
                            vectors,
                            candidateLimit,
                            warmup,
                            Math.max(30, sequential / 2)));
                }
                rankingOnly = rankingSettings(24);
                Optional<Double> distance = optionalDouble("PREFERENCE_RETRIEVAL_MAX_DISTANCE_FOR_ABSTENTION");
                Optional<Double> minScore = optionalDouble("PREFERENCE_RETRIEVAL_MIN_RERANK_SCORE");
                if (distance.isPresent() && minScore.isPresent()) {
                    RetrievalRuntimeSettings abstention = new RetrievalRuntimeSettings(
                            RetrievalStrategyId.EMBEDDING_RERANKER_ABSTENTION_V1,
                            Duration.ofSeconds(60),
                            FallbackPolicy.NONE,
                            null,
                            distance.get(),
                            minScore.get(),
                            24,
                            true);
                    configurations.add(runConfiguration(
                            "C-embedding-rerank-abstention",
                            abstention,
                            reranker,
                            evalUser,
                            embeddings,
                            vectors,
                            24,
                            warmup,
                            Math.max(30, sequential / 2)));
                    notes.append("C used operator-supplied experimental thresholds only. ");
                } else {
                    notes.append("C skipped: experimental abstention thresholds were not configured. ")
                            .append("Milestone 5 values were not inserted. ")
                            .append("Ranking-cost measurements use wide acceptance (distance<=2, score>=-1e9) ")
                            .append("so latency reflects rerank work rather than a chosen production cutoff. ");
                }
            }

            List<RetrievalBenchmarkReport.ConcurrencyResult> concurrency = new ArrayList<>();
            for (int level : List.of(1, 5, 10)) {
                concurrency.add(runConcurrency(
                        "embedding-only-v1",
                        level,
                        RetrievalRuntimeSettings.embeddingOnly(null),
                        Optional.empty(),
                        evalUser,
                        embeddings,
                        vectors,
                        warmup,
                        concurrencyRequests));
            }
            if (rankingOnly != null) {
                for (int level : List.of(1, 5, 10)) {
                    concurrency.add(runConcurrency(
                            "embedding-reranker-ranking-cost",
                            level,
                            rankingOnly,
                            reranker,
                            evalUser,
                            embeddings,
                            vectors,
                            warmup,
                            concurrencyRequests));
                }
            }

            String environment = environmentSummary(postgresVersion, model, dimensions, rerankEnabled);
            String budget = latencyBudget(configurations);
            RetrievalBenchmarkReport report = new RetrievalBenchmarkReport(
                    "Preference retrieval performance benchmark",
                    notes.toString(),
                    Instant.now().toString(),
                    environment,
                    configurations,
                    concurrency,
                    budget);

            Path directory = Path.of(env("RETRIEVAL_BENCHMARK_REPORT_DIR", "target/eval-reports"));
            Files.createDirectories(directory);
            Path json = directory.resolve("preference-retrieval-benchmark.json");
            Path markdown = directory.resolve("preference-retrieval-benchmark.md");
            RetrievalBenchmarkJsonReportWriter.write(json, report);
            RetrievalBenchmarkMarkdownReportWriter.write(markdown, report);
            System.out.println("Preference retrieval benchmark finished.");
            System.out.println("JSON report: " + json.toAbsolutePath());
            System.out.println("Markdown report: " + markdown.toAbsolutePath());
            System.exit(0);
        } finally {
            try {
                jdbc.update("DELETE FROM users WHERE id = ? AND spotify_user_id = ?",
                        evalUser.value().value(), "eval-bench-" + evalUser.value());
            } catch (RuntimeException ignored) {
                // container discarded next
            }
            if (postgres.isRunning()) {
                postgres.stop();
            }
        }
    }

    static Optional<String> unavailableReason(String enabled, String provider, String baseUrl) {
        if (!Boolean.parseBoolean(enabled)) {
            return Optional.of("Set PREFERENCE_RETRIEVAL_BENCHMARK_ENABLED=true to opt in. "
                    + "Ordinary mvn test does not call Ollama or llama.cpp.");
        }
        if (provider == null || !provider.equalsIgnoreCase("ollama")) {
            return Optional.of("Benchmarks currently require PREFERENCE_EMBEDDING_PROVIDER=ollama.");
        }
        if (baseUrl == null || !(baseUrl.startsWith("http://") || baseUrl.startsWith("https://"))) {
            return Optional.of("PREFERENCE_EMBEDDING_BASE_URL must be a local Ollama URL.");
        }
        return Optional.empty();
    }

    private static RetrievalRuntimeSettings rankingSettings(int candidateLimit) {
        return new RetrievalRuntimeSettings(
                RetrievalStrategyId.EMBEDDING_RERANKER_ABSTENTION_V1,
                Duration.ofSeconds(60),
                FallbackPolicy.NONE,
                null,
                2.0d,
                -1_000_000_000d,
                candidateLimit,
                true);
    }

    private static RetrievalBenchmarkReport.ConfigurationResult runConfiguration(
            String name,
            RetrievalRuntimeSettings settings,
            Optional<PreferenceMemoryRerankerPort> reranker,
            UserId userId,
            PreferenceEmbeddingPort embeddings,
            PreferenceMemorySearchPort vectors,
            int candidateLimit,
            int warmup,
            int iterations) {
        SearchPreferenceMemoriesService service = service(userId, embeddings, vectors, settings, reranker);
        for (int i = 0; i < warmup; i++) {
            service.retrieve(QUERIES.get(i % QUERIES.size()), 5);
        }
        LatencyStats total = new LatencyStats();
        LatencyStats embedding = new LatencyStats();
        LatencyStats vectorSearch = new LatencyStats();
        LatencyStats rerank = new LatencyStats();
        LatencyStats abstention = new LatencyStats();
        for (int i = 0; i < iterations; i++) {
            String query = QUERIES.get(i % QUERIES.size());
            Instant started = Instant.now();
            try {
                PreferenceRetrievalResult result = service.retrieve(query, 5);
                long nanos = Duration.between(started, Instant.now()).toNanos();
                if (result.status().name().equals("RETRIEVAL_UNAVAILABLE")) {
                    total.recordFailure();
                } else {
                    total.recordSuccess(nanos);
                    recordStage(embedding, result.timing().embedding());
                    recordStage(vectorSearch, result.timing().vectorSearch());
                    recordStage(rerank, result.timing().rerank());
                    recordStage(abstention, result.timing().abstention());
                }
            } catch (RuntimeException ex) {
                total.recordFailure();
            }
        }
        return new RetrievalBenchmarkReport.ConfigurationResult(
                name,
                candidateLimit,
                total.snapshot(),
                embedding.snapshot(),
                vectorSearch.snapshot(),
                rerank.snapshot(),
                abstention.snapshot());
    }

    private static RetrievalBenchmarkReport.ConcurrencyResult runConcurrency(
            String strategy,
            int concurrency,
            RetrievalRuntimeSettings settings,
            Optional<PreferenceMemoryRerankerPort> reranker,
            UserId userId,
            PreferenceEmbeddingPort embeddings,
            PreferenceMemorySearchPort vectors,
            int warmup,
            int totalRequests) throws Exception {
        SearchPreferenceMemoriesService service = service(userId, embeddings, vectors, settings, reranker);
        for (int i = 0; i < warmup; i++) {
            service.retrieve(QUERIES.get(i % QUERIES.size()), 5);
        }
        LatencyStats latency = new LatencyStats();
        LatencyStats embedding = new LatencyStats();
        LatencyStats vectorSearch = new LatencyStats();
        LatencyStats rerank = new LatencyStats();
        AtomicInteger timeouts = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();
        int requestsPerWorker = Math.max(1, (int) Math.ceil(totalRequests / (double) concurrency));
        int scheduled = requestsPerWorker * concurrency;
        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        CountDownLatch start = new CountDownLatch(1);
        Instant wallStart = Instant.now();
        List<Future<?>> futures = new ArrayList<>();
        for (int worker = 0; worker < concurrency; worker++) {
            futures.add(pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                for (int i = 0; i < requestsPerWorker; i++) {
                    String query = QUERIES.get(i % QUERIES.size());
                    Instant started = Instant.now();
                    try {
                        PreferenceRetrievalResult result = service.retrieve(query, 5);
                        long nanos = Duration.between(started, Instant.now()).toNanos();
                        if (result.status().name().equals("RETRIEVAL_UNAVAILABLE")) {
                            errors.incrementAndGet();
                            if ("OVERALL_TIMEOUT".equals(result.failureCode())
                                    || "TIMEOUT".equals(result.failureCode())) {
                                timeouts.incrementAndGet();
                            }
                            latency.recordFailure();
                        } else {
                            latency.recordSuccess(nanos);
                            recordStage(embedding, result.timing().embedding());
                            recordStage(vectorSearch, result.timing().vectorSearch());
                            recordStage(rerank, result.timing().rerank());
                        }
                    } catch (RuntimeException ex) {
                        errors.incrementAndGet();
                        latency.recordFailure();
                    }
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> future : futures) {
            future.get(20, TimeUnit.MINUTES);
        }
        pool.shutdownNow();
        double wallSeconds = Math.max(0.001d, Duration.between(wallStart, Instant.now()).toMillis() / 1000d);
        double throughput = latency.count() / wallSeconds;
        return new RetrievalBenchmarkReport.ConcurrencyResult(
                strategy,
                concurrency,
                throughput,
                timeouts.get() / (double) scheduled,
                errors.get() / (double) scheduled,
                latency.snapshot(),
                embedding.snapshot(),
                vectorSearch.snapshot(),
                rerank.snapshot());
    }

    private static SearchPreferenceMemoriesService service(
            UserId userId,
            PreferenceEmbeddingPort embeddings,
            PreferenceMemorySearchPort vectors,
            RetrievalRuntimeSettings settings,
            Optional<PreferenceMemoryRerankerPort> reranker) {
        return new SearchPreferenceMemoriesService(
                () -> userId,
                () -> true,
                embeddings,
                vectors,
                settings,
                NoOpMetrics.INSTANCE,
                reranker);
    }

    private static void recordStage(LatencyStats stats, Duration duration) {
        if (duration == null) {
            return;
        }
        stats.recordSuccess(duration.toNanos());
    }

    private static String latencyBudget(List<RetrievalBenchmarkReport.ConfigurationResult> configurations) {
        if (configurations.isEmpty()) {
            return "No configurations measured.";
        }
        RetrievalBenchmarkReport.ConfigurationResult baseline = configurations.getFirst();
        StringBuilder notes = new StringBuilder();
        notes.append("Baseline ").append(baseline.name())
                .append(" p50=").append(String.format(java.util.Locale.ROOT, "%.2f", baseline.total().p50Ms()))
                .append("ms p95=")
                .append(String.format(java.util.Locale.ROOT, "%.2f", baseline.total().p95Ms()))
                .append("ms. ");
        if (configurations.size() > 1) {
            RetrievalBenchmarkReport.ConfigurationResult withRerank = configurations.get(1);
            double overhead = withRerank.total().p50Ms() - baseline.total().p50Ms();
            notes.append("First rerank configuration p50 overhead ≈ ")
                    .append(String.format(java.util.Locale.ROOT, "%.2f", overhead))
                    .append("ms. ");
        }
        notes.append("Provisional targets (not SLAs): embedding-only p95 ≤ 500ms; ")
                .append("experimental rerank path p95 ≤ 2000ms on local hardware. ")
                .append("Synchronous reranking remains appropriate only for low QPS interactive flows. ")
                .append("Do not treat Milestone 5 quality thresholds as production latency SLOs.");
        return notes.toString();
    }

    private static String environmentSummary(
            String postgresVersion, String model, int dimensions, boolean rerankEnabled) {
        return "os=" + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + "; java=" + System.getProperty("java.version")
                + "; cpus=" + Runtime.getRuntime().availableProcessors()
                + "; maxHeapMb=" + (Runtime.getRuntime().maxMemory() / (1024 * 1024))
                + "; embeddingModel=" + model
                + "; dimensions=" + dimensions
                + "; postgres=" + (postgresVersion == null ? "unknown" : postgresVersion.replace('\n', ' '))
                + "; db=Testcontainers pgvector/pgvector:0.8.7-pg16-bookworm on same machine"
                + "; rerank=" + rerankEnabled
                + "; ollama=" + env("PREFERENCE_BENCHMARK_OLLAMA_VERSION", "unknown")
                + "; host=" + env("PREFERENCE_BENCHMARK_HOST", "same-machine");
    }

    private static Optional<Double> optionalDouble(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(Double.parseDouble(value.trim()));
    }

    private static int parsePositive(String raw, int fallback) {
        try {
            int value = Integer.parseInt(raw);
            return value > 0 ? value : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }

    private enum NoOpMetrics implements com.gabriele.spotifyai.application.port.out.PreferenceRetrievalMetricsPort {
        INSTANCE;

        @Override
        public void recordRetrieval(String strategyId,
                                    com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalStatus status,
                                    Duration total) {
        }

        @Override
        public void recordEmbedding(Duration duration, boolean success) {
        }

        @Override
        public void recordVectorSearch(Duration duration, boolean success) {
        }

        @Override
        public void recordRerank(Duration duration, boolean success, int candidateCount) {
        }

        @Override
        public void recordFallback(String strategyId) {
        }

        @Override
        public void recordTimeout(String stage) {
        }
    }
}
