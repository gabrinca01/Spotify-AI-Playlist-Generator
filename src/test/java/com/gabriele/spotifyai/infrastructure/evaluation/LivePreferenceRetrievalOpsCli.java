package com.gabriele.spotifyai.infrastructure.evaluation;

import com.gabriele.spotifyai.SpotifyAiPlaylistGeneratorApplication;
import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalResult;
import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryIndexPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRerankerPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemorySearchPort;
import com.gabriele.spotifyai.application.port.out.PreferenceRetrievalAvailabilityPort;
import com.gabriele.spotifyai.application.port.out.PreferenceRetrievalMetricsPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.PreferenceContentHasher;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings;
import com.gabriele.spotifyai.application.service.SearchPreferenceMemoriesService;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.monitoring.PreferenceRetrievalHealthIndicator;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Opt-in live operational probe. Not part of {@code mvn test}.
 *
 * <pre>
 *   PREFERENCE_RETRIEVAL_OPS_ENABLED=true
 *   PREFERENCE_RETRIEVAL_ENABLED=true
 *   PREFERENCE_EMBEDDING_PROVIDER=ollama
 * </pre>
 */
public final class LivePreferenceRetrievalOpsCli {

    private LivePreferenceRetrievalOpsCli() {
    }

    public static void main(String[] args) throws Exception {
        if (!Boolean.parseBoolean(env("PREFERENCE_RETRIEVAL_OPS_ENABLED", "false"))) {
            System.err.println("Set PREFERENCE_RETRIEVAL_OPS_ENABLED=true to opt in.");
            System.exit(2);
            return;
        }
        String scenario = args.length == 0 ? "baseline" : args[0];
        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(SpotifyAiPlaylistGeneratorApplication.class)
                .web(WebApplicationType.SERVLET)
                .run("--server.port=8081")) {
            switch (scenario) {
                case "baseline" -> baseline(ctx);
                case "timeout" -> timeout(ctx);
                case "retrieve" -> retrieveOnce(ctx, "energetic workout music");
                case "repeat" -> repeat(ctx, args.length > 1 ? Integer.parseInt(args[1]) : 12);
                case "cb-cycle" -> circuitCycle(ctx);
                case "db-cycle" -> databaseCycle(ctx);
                case "rerank-cycle" -> rerankCycle(ctx);
                case "rerank-cb-cycle" -> rerankCircuitCycle(ctx);
                case "seed" -> {
                    UserId userId = seed(ctx);
                    System.out.println("OPS_USER_ID=" + userId.value());
                }
                case "health" -> health(ctx);
                case "metrics" -> metrics(ctx);
                case "breakers" -> breakers(ctx);
                default -> throw new IllegalArgumentException("Unknown scenario: " + scenario);
            }
        }
    }

    private static void baseline(ConfigurableApplicationContext ctx) {
        health(ctx);
        breakers(ctx);
        UserId userId = seed(ctx);
        SearchPreferenceMemoriesService service = service(ctx, userId, ctx.getBean(RetrievalRuntimeSettings.class));
        Instant started = Instant.now();
        PreferenceRetrievalResult result = service.retrieve("energetic workout music", 5);
        printResult("baseline", result, started);
        metrics(ctx);
        breakers(ctx);
        cleanup(ctx, userId);
    }

    private static void timeout(ConfigurableApplicationContext ctx) {
        UserId userId = seed(ctx);
        RetrievalRuntimeSettings base = ctx.getBean(RetrievalRuntimeSettings.class);
        RetrievalRuntimeSettings shortTimeout = new RetrievalRuntimeSettings(
                base.strategy(),
                Duration.ofMillis(50),
                base.fallbackPolicy(),
                base.maxCosineDistance(),
                base.maxDistanceForAbstention(),
                base.minRerankScore(),
                base.rerankCandidateLimit(),
                base.rerankRequired());
        SearchPreferenceMemoriesService service = service(ctx, userId, shortTimeout);
        Instant started = Instant.now();
        PreferenceRetrievalResult result = service.retrieve("energetic workout music", 5);
        printResult("timeout", result, started);
        cleanup(ctx, userId);
    }

    private static void databaseCycle(ConfigurableApplicationContext ctx) throws InterruptedException {
        String existing = env("PREFERENCE_RETRIEVAL_OPS_USER_ID", "");
        if (existing.isBlank()) {
            throw new IllegalStateException("PREFERENCE_RETRIEVAL_OPS_USER_ID is required for db-cycle");
        }
        UserId userId = UserId.of(existing);
        SearchPreferenceMemoriesService service = service(ctx, userId, ctx.getBean(RetrievalRuntimeSettings.class));
        Instant started = Instant.now();
        printResult("db-before", service.retrieve("energetic workout music", 5), started);
        System.out.println("db-cycle waiting 25s for database outage");
        Thread.sleep(25_000);
        started = Instant.now();
        printResult("db-during", service.retrieve("energetic workout music", 5), started);
        metrics(ctx);
    }

    private static void rerankCycle(ConfigurableApplicationContext ctx) throws InterruptedException {
        String existing = env("PREFERENCE_RETRIEVAL_OPS_USER_ID", "");
        if (existing.isBlank()) {
            throw new IllegalStateException("PREFERENCE_RETRIEVAL_OPS_USER_ID is required for rerank-cycle");
        }
        UserId userId = UserId.of(existing);
        SearchPreferenceMemoriesService service = service(ctx, userId, ctx.getBean(RetrievalRuntimeSettings.class));
        Instant started = Instant.now();
        printResult("rerank-before", service.retrieve("energetic workout music", 5), started);
        breakers(ctx);
        System.out.println("rerank-cycle waiting 20s for reranker outage");
        Thread.sleep(20_000);
        started = Instant.now();
        printResult("rerank-during", service.retrieve("energetic workout music", 5), started);
        breakers(ctx);
        metrics(ctx);
        System.out.println("rerank-cycle waiting 40s for reranker restore");
        Thread.sleep(40_000);
        started = Instant.now();
        printResult("rerank-after", service.retrieve("energetic workout music", 5), started);
        breakers(ctx);
        metrics(ctx);
    }

    private static void rerankCircuitCycle(ConfigurableApplicationContext ctx) throws InterruptedException {
        String existing = env("PREFERENCE_RETRIEVAL_OPS_USER_ID", "");
        if (existing.isBlank()) {
            throw new IllegalStateException("PREFERENCE_RETRIEVAL_OPS_USER_ID is required for rerank-cb-cycle");
        }
        UserId userId = UserId.of(existing);
        SearchPreferenceMemoriesService service = service(ctx, userId, ctx.getBean(RetrievalRuntimeSettings.class));
        for (int i = 1; i <= 10; i++) {
            Instant started = Instant.now();
            PreferenceRetrievalResult result = service.retrieve("energetic workout music", 5);
            printResult("rerank-cb-open-" + i, result, started);
            breakers(ctx);
        }
        System.out.println("rerank-cb-cycle waiting 50s for open-state wait and provider restore");
        Thread.sleep(50_000);
        breakers(ctx);
        for (int i = 1; i <= 3; i++) {
            Instant started = Instant.now();
            PreferenceRetrievalResult result = service.retrieve("energetic workout music", 5);
            printResult("rerank-cb-recover-" + i, result, started);
            breakers(ctx);
        }
        metrics(ctx);
    }

    private static void circuitCycle(ConfigurableApplicationContext ctx) throws InterruptedException {
        String existing = env("PREFERENCE_RETRIEVAL_OPS_USER_ID", "");
        if (existing.isBlank()) {
            throw new IllegalStateException("PREFERENCE_RETRIEVAL_OPS_USER_ID is required for cb-cycle");
        }
        UserId userId = UserId.of(existing);
        SearchPreferenceMemoriesService service = service(ctx, userId, ctx.getBean(RetrievalRuntimeSettings.class));
        for (int i = 1; i <= 12; i++) {
            Instant started = Instant.now();
            PreferenceRetrievalResult result = service.retrieve("energetic workout music", 5);
            printResult("cb-open-" + i, result, started);
            breakers(ctx);
        }
        System.out.println("cb-cycle waiting 50s for open-state wait and provider restore");
        Thread.sleep(50_000);
        breakers(ctx);
        for (int i = 1; i <= 3; i++) {
            Instant started = Instant.now();
            PreferenceRetrievalResult result = service.retrieve("energetic workout music", 5);
            printResult("cb-recover-" + i, result, started);
            breakers(ctx);
        }
    }

    private static void repeat(ConfigurableApplicationContext ctx, int times) {
        String existing = env("PREFERENCE_RETRIEVAL_OPS_USER_ID", "");
        if (existing.isBlank()) {
            throw new IllegalStateException("PREFERENCE_RETRIEVAL_OPS_USER_ID is required for repeat");
        }
        UserId userId = UserId.of(existing);
        SearchPreferenceMemoriesService service = service(ctx, userId, ctx.getBean(RetrievalRuntimeSettings.class));
        for (int i = 1; i <= times; i++) {
            Instant started = Instant.now();
            PreferenceRetrievalResult result = service.retrieve("energetic workout music", 5);
            printResult("repeat-" + i, result, started);
            breakers(ctx);
        }
        metrics(ctx);
    }

    private static void retrieveOnce(ConfigurableApplicationContext ctx, String query) {
        String existing = env("PREFERENCE_RETRIEVAL_OPS_USER_ID", "");
        boolean seededHere = existing.isBlank();
        UserId userId = seededHere ? seed(ctx) : UserId.of(existing);
        SearchPreferenceMemoriesService service = service(ctx, userId, ctx.getBean(RetrievalRuntimeSettings.class));
        Instant started = Instant.now();
        PreferenceRetrievalResult result = service.retrieve(query, 5);
        printResult("retrieve", result, started);
        breakers(ctx);
        metrics(ctx);
        if (seededHere) {
            cleanup(ctx, userId);
        }
    }

    private static void health(ConfigurableApplicationContext ctx) {
        PreferenceRetrievalHealthIndicator indicator = ctx.getBean(PreferenceRetrievalHealthIndicator.class);
        var health = indicator.health();
        System.out.println("preferenceRetrieval.status=" + health.getStatus());
        health.getDetails().forEach((key, value) -> System.out.println("preferenceRetrieval." + key + "=" + value));
        boolean beans = ctx.getBeanNamesForType(PreferenceEmbeddingPort.class).length > 0;
        System.out.println("embeddingPortPresent=" + beans);
        System.out.println("rerankerPresent=" + (ctx.getBeanNamesForType(PreferenceMemoryRerankerPort.class).length > 0));
        System.out.println("strategy=" + ctx.getBean(RetrievalRuntimeSettings.class).strategy().id());
        System.out.println("overallTimeout=" + ctx.getBean(RetrievalRuntimeSettings.class).overallTimeout());
        System.out.println("fallback=" + ctx.getBean(RetrievalRuntimeSettings.class).fallbackPolicy());
    }

    private static void metrics(ConfigurableApplicationContext ctx) {
        MeterRegistry registry = ctx.getBean(MeterRegistry.class);
        registry.getMeters().stream()
                .map(Meter::getId)
                .filter(id -> id.getName().startsWith("preference."))
                .sorted((a, b) -> a.getName().compareTo(b.getName()))
                .forEach(id -> System.out.println("metric=" + id.getName() + " tags=" + id.getTags()));
        List<String> circuitMeters = registry.getMeters().stream()
                .map(meter -> meter.getId().getName())
                .filter(name -> name.contains("circuitbreaker") || name.contains("resilience4j"))
                .distinct()
                .sorted()
                .toList();
        System.out.println("circuitBreakerMeters=" + circuitMeters);
    }

    private static void breakers(ConfigurableApplicationContext ctx) {
        CircuitBreakerRegistry registry = ctx.getBean(CircuitBreakerRegistry.class);
        for (String name : List.of("preference-embedding", "preference-rerank")) {
            CircuitBreaker breaker = registry.circuitBreaker(name);
            System.out.println("cb." + name + ".state=" + breaker.getState()
                    + " failures=" + breaker.getMetrics().getNumberOfFailedCalls()
                    + " success=" + breaker.getMetrics().getNumberOfSuccessfulCalls()
                    + " notPermitted=" + breaker.getMetrics().getNumberOfNotPermittedCalls());
        }
    }

    private static UserId seed(ConfigurableApplicationContext ctx) {
        UserId userId = UserId.generate();
        JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
        jdbc.update("""
                INSERT INTO users (id, spotify_user_id, access_token, token_expires_at)
                VALUES (?, ?, 'ops-not-a-spotify-token', now() + interval '1 hour')
                """, userId.value().value(), "ops-retrieval-" + userId.value());
        PreferenceMemory memory = PreferenceMemory.confirmedFromOnboarding(
                userId, "I prefer energetic electronic music when I work out.");
        ctx.getBean(PreferenceMemoryRepositoryPort.class).insertAll(List.of(memory));
        EmbeddingVector vector = ctx.getBean(PreferenceEmbeddingPort.class)
                .embed(memory.getContent());
        ctx.getBean(PreferenceMemoryIndexPort.class).upsert(
                memory.getId(), userId, vector, PreferenceContentHasher.sha256Hex(memory.getContent()));
        jdbc.update("UPDATE preference_memories SET indexing_status = 'INDEXED' WHERE id = ?",
                memory.getId().value().value());
        System.out.println("seededUser=" + userId.value() + " dims=" + vector.dimensions()
                + " model=" + vector.model());
        return userId;
    }

    private static void cleanup(ConfigurableApplicationContext ctx, UserId userId) {
        JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
        jdbc.update("DELETE FROM users WHERE id = ?", userId.value().value());
    }

    private static SearchPreferenceMemoriesService service(
            ConfigurableApplicationContext ctx,
            UserId userId,
            RetrievalRuntimeSettings settings) {
        Optional<PreferenceMemoryRerankerPort> reranker =
                ctx.getBeanNamesForType(PreferenceMemoryRerankerPort.class).length == 0
                        ? Optional.empty()
                        : Optional.of(ctx.getBean(PreferenceMemoryRerankerPort.class));
        return new SearchPreferenceMemoriesService(
                () -> userId,
                ctx.getBean(PreferenceRetrievalAvailabilityPort.class),
                ctx.getBean(PreferenceEmbeddingPort.class),
                ctx.getBean(PreferenceMemorySearchPort.class),
                settings,
                ctx.getBean(PreferenceRetrievalMetricsPort.class),
                reranker);
    }

    private static void printResult(String scenario, PreferenceRetrievalResult result, Instant started) {
        System.out.println("scenario=" + scenario
                + " status=" + result.status()
                + " code=" + result.failureCode()
                + " matches=" + result.matches().size()
                + " elapsedMs=" + Duration.between(started, Instant.now()).toMillis()
                + " strategy=" + result.strategyId());
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
