package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalResult;
import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalResult.RetrievalTiming;
import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalStatus;
import com.gabriele.spotifyai.application.port.in.SearchPreferenceMemoriesUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRerankerPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemorySearchPort;
import com.gabriele.spotifyai.application.port.out.PreferenceRetrievalAvailabilityPort;
import com.gabriele.spotifyai.application.port.out.PreferenceRetrievalMetricsPort;
import com.gabriele.spotifyai.application.preference.CombinedAbstentionFilter;
import com.gabriele.spotifyai.application.preference.CosineDistanceFilter;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.RerankCandidate;
import com.gabriele.spotifyai.application.preference.RerankedMemory;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings.FallbackPolicy;
import com.gabriele.spotifyai.application.preference.RetrievalStrategyId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import com.gabriele.spotifyai.shared.exception.PreferenceRerankException;
import com.gabriele.spotifyai.shared.exception.RetrievalUnavailableException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Embeds an explicit search query and reads the closest confirmed memories.
 *
 * <p>Flow: resolve user → embed query → vector search → release DB work → optional
 * rerank → acceptance rules → typed result. No transaction spans embedding or rerank HTTP.
 * Spotify catalogue data is never sent to providers. Matches are data, not planner instructions.
 */
@Slf4j
@Service
public class SearchPreferenceMemoriesService implements SearchPreferenceMemoriesUseCase {

    static final int MAX_QUERY_LENGTH = 500;
    static final int DEFAULT_LIMIT = 5;
    static final int MAX_LIMIT = 10;

    private final CurrentUserPort currentUserPort;
    private final PreferenceRetrievalAvailabilityPort retrievalAvailability;
    private final PreferenceEmbeddingPort embeddingPort;
    private final PreferenceMemorySearchPort searchPort;
    private final RetrievalRuntimeSettings settings;
    private final PreferenceRetrievalMetricsPort metrics;
    private final Optional<PreferenceMemoryRerankerPort> reranker;

    @Autowired
    public SearchPreferenceMemoriesService(
            CurrentUserPort currentUserPort,
            PreferenceRetrievalAvailabilityPort retrievalAvailability,
            PreferenceEmbeddingPort embeddingPort,
            PreferenceMemorySearchPort searchPort,
            RetrievalRuntimeSettings settings,
            PreferenceRetrievalMetricsPort metrics,
            Optional<PreferenceMemoryRerankerPort> reranker) {
        this.currentUserPort = currentUserPort;
        this.retrievalAvailability = retrievalAvailability;
        this.embeddingPort = embeddingPort;
        this.searchPort = searchPort;
        this.settings = settings;
        this.metrics = metrics;
        this.reranker = reranker == null ? Optional.empty() : reranker;
    }

    /** Test and evaluation helper when metrics and reranker are unused. */
    public SearchPreferenceMemoriesService(
            CurrentUserPort currentUserPort,
            PreferenceRetrievalAvailabilityPort retrievalAvailability,
            PreferenceEmbeddingPort embeddingPort,
            PreferenceMemorySearchPort searchPort,
            RetrievalRuntimeSettings settings) {
        this(currentUserPort, retrievalAvailability, embeddingPort, searchPort, settings,
                NoOpRetrievalMetrics.INSTANCE, Optional.empty());
    }

    @Override
    public PreferenceRetrievalResult retrieve(String query, Integer limit) {
        Instant started = Instant.now();
        Instant deadline = started.plus(settings.overallTimeout());
        String strategyId = settings.strategy().id();
        Duration embeddingDuration = null;
        Duration searchDuration = null;
        Duration rerankDuration = null;
        Duration abstentionDuration = null;

        if (!retrievalAvailability.canSearch()) {
            return unavailable(strategyId, "RETRIEVAL_UNAVAILABLE", "Preference retrieval is not available",
                    timing(embeddingDuration, searchDuration, rerankDuration, abstentionDuration, started));
        }

        String text;
        int boundedLimit;
        try {
            text = requireQuery(query);
            boundedLimit = requireLimit(limit);
        } catch (ValidationException ex) {
            throw ex;
        }

        UserId userId = currentUserPort.getCurrentUserId();
        log.info("Preference retrieval started: strategy={} userId={} limit={}",
                strategyId, userId.value(), boundedLimit);

        EmbeddingVector queryVector;
        Instant embedStart = Instant.now();
        try {
            queryVector = runWithinDeadline(deadline, "embedding", () -> embeddingPort.embed(text));
            embeddingDuration = Duration.between(embedStart, Instant.now());
            ensureDeadline(deadline, "embedding");
            metrics.recordEmbedding(embeddingDuration, true);
        } catch (OverallTimeoutException ex) {
            metrics.recordTimeout("overall");
            return unavailable(strategyId, "OVERALL_TIMEOUT", "Preference retrieval overall timeout",
                    timing(embeddingDuration, searchDuration, rerankDuration, abstentionDuration, started));
        } catch (PreferenceEmbeddingException ex) {
            embeddingDuration = Duration.between(embedStart, Instant.now());
            metrics.recordEmbedding(embeddingDuration, false);
            if (ex.getErrorCode() != null && ex.getErrorCode().contains("TIMEOUT")) {
                metrics.recordTimeout("embedding");
            }
            return unavailable(strategyId, safeCode(ex.getErrorCode(), "EMBEDDING_UNAVAILABLE"),
                    "Embedding provider failed",
                    timing(embeddingDuration, searchDuration, rerankDuration, abstentionDuration, started));
        } catch (RuntimeException ex) {
            embeddingDuration = Duration.between(embedStart, Instant.now());
            metrics.recordEmbedding(embeddingDuration, false);
            return unavailable(strategyId, "EMBEDDING_UNAVAILABLE", "Embedding provider failed",
                    timing(embeddingDuration, searchDuration, rerankDuration, abstentionDuration, started));
        }

        List<PreferenceMemoryMatch> candidates;
        Instant searchStart = Instant.now();
        int fetchLimit = settings.rerankRequired()
                ? Math.min(50, Math.max(boundedLimit, settings.rerankCandidateLimit()))
                : boundedLimit;
        try {
            candidates = runWithinDeadline(
                    deadline, "vector_search", () -> searchPort.search(userId, queryVector, fetchLimit));
            searchDuration = Duration.between(searchStart, Instant.now());
            ensureDeadline(deadline, "vector_search");
            metrics.recordVectorSearch(searchDuration, true);
        } catch (OverallTimeoutException ex) {
            metrics.recordTimeout("overall");
            return unavailable(strategyId, "OVERALL_TIMEOUT", "Preference retrieval overall timeout",
                    timing(embeddingDuration, searchDuration, rerankDuration, abstentionDuration, started));
        } catch (RuntimeException ex) {
            searchDuration = Duration.between(searchStart, Instant.now());
            metrics.recordVectorSearch(searchDuration, false);
            return unavailable(strategyId, "DATABASE_UNAVAILABLE", "Preference search database failed",
                    timing(embeddingDuration, searchDuration, rerankDuration, abstentionDuration, started));
        }

        PreferenceRetrievalResult result;
        if (settings.strategy() == RetrievalStrategyId.EMBEDDING_RERANKER_ABSTENTION_V1) {
            result = retrieveWithRerank(
                    text, candidates, boundedLimit, strategyId, deadline, started,
                    embeddingDuration, searchDuration);
        } else {
            Instant acceptStart = Instant.now();
            List<PreferenceMemoryMatch> kept = CosineDistanceFilter.apply(
                    candidates, settings.maxCosineDistance());
            abstentionDuration = Duration.between(acceptStart, Instant.now());
            RetrievalTiming timing = timing(
                    embeddingDuration, searchDuration, null, abstentionDuration, started);
            result = kept.isEmpty()
                    ? PreferenceRetrievalResult.none(strategyId, timing)
                    : PreferenceRetrievalResult.found(strategyId, kept, timing);
        }

        return complete(result, userId, candidates.size());
    }

    @Override
    public List<PreferenceMemoryMatch> search(String query, Integer limit) {
        PreferenceRetrievalResult result = retrieve(query, limit);
        if (result.status() == PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE) {
            throw new RetrievalUnavailableException(result.failureCode(), result.failureMessage());
        }
        return result.matches();
    }

    private PreferenceRetrievalResult retrieveWithRerank(
            String query,
            List<PreferenceMemoryMatch> candidates,
            int boundedLimit,
            String strategyId,
            Instant deadline,
            Instant started,
            Duration embeddingDuration,
            Duration searchDuration) {
        Duration rerankDuration = null;
        Duration abstentionDuration = null;

        if (candidates.isEmpty()) {
            RetrievalTiming timing = timing(embeddingDuration, searchDuration, null, Duration.ZERO, started);
            return PreferenceRetrievalResult.none(strategyId, timing);
        }

        if (reranker.isEmpty()) {
            if (settings.fallbackPolicy() == FallbackPolicy.EMBEDDING_ONLY) {
                metrics.recordFallback(strategyId);
                return embeddingOnlyFallback(
                        candidates, boundedLimit, strategyId, started, embeddingDuration, searchDuration);
            }
            return PreferenceRetrievalResult.unavailable(
                    strategyId,
                    "RERANKER_UNAVAILABLE",
                    "Reranker is required but not configured",
                    timing(embeddingDuration, searchDuration, null, null, started));
        }

        List<PreferenceMemoryMatch> forRerank = candidates.size() <= settings.rerankCandidateLimit()
                ? candidates
                : candidates.subList(0, settings.rerankCandidateLimit());
        List<RerankCandidate> rerankInput = new ArrayList<>(forRerank.size());
        for (int i = 0; i < forRerank.size(); i++) {
            PreferenceMemoryMatch match = forRerank.get(i);
            rerankInput.add(new RerankCandidate(
                    match.memoryId().value().toString(), match.content(), i + 1));
        }

        List<RerankedMemory> scores;
        Instant rerankStart = Instant.now();
        try {
            scores = runWithinDeadline(deadline, "rerank", () -> reranker.get().rerank(query, rerankInput));
            rerankDuration = Duration.between(rerankStart, Instant.now());
            ensureDeadline(deadline, "rerank");
            metrics.recordRerank(rerankDuration, true, forRerank.size());
        } catch (OverallTimeoutException ex) {
            metrics.recordTimeout("overall");
            return PreferenceRetrievalResult.unavailable(
                    strategyId,
                    "OVERALL_TIMEOUT",
                    "Preference retrieval overall timeout",
                    timing(embeddingDuration, searchDuration, rerankDuration, null, started));
        } catch (PreferenceRerankException ex) {
            rerankDuration = Duration.between(rerankStart, Instant.now());
            metrics.recordRerank(rerankDuration, false, forRerank.size());
            if (ex.getErrorCode() != null && ex.getErrorCode().contains("TIMEOUT")) {
                metrics.recordTimeout("rerank");
            }
            if (settings.fallbackPolicy() == FallbackPolicy.EMBEDDING_ONLY) {
                metrics.recordFallback(strategyId);
                return embeddingOnlyFallback(
                        candidates, boundedLimit, strategyId, started, embeddingDuration, searchDuration);
            }
            return PreferenceRetrievalResult.unavailable(
                    strategyId,
                    safeCode(ex.getErrorCode(), "RERANKER_UNAVAILABLE"),
                    "Reranker failed",
                    timing(embeddingDuration, searchDuration, rerankDuration, null, started));
        } catch (RuntimeException ex) {
            rerankDuration = Duration.between(rerankStart, Instant.now());
            metrics.recordRerank(rerankDuration, false, forRerank.size());
            if (settings.fallbackPolicy() == FallbackPolicy.EMBEDDING_ONLY) {
                metrics.recordFallback(strategyId);
                return embeddingOnlyFallback(
                        candidates, boundedLimit, strategyId, started, embeddingDuration, searchDuration);
            }
            return PreferenceRetrievalResult.unavailable(
                    strategyId,
                    "RERANKER_UNAVAILABLE",
                    "Reranker failed",
                    timing(embeddingDuration, searchDuration, rerankDuration, null, started));
        }

        Instant acceptStart = Instant.now();
        Double maxDistance = settings.maxDistanceForAbstention();
        Double minScore = settings.minRerankScore();
        if (maxDistance == null || minScore == null) {
            return PreferenceRetrievalResult.unavailable(
                    strategyId,
                    "STRATEGY_MISCONFIGURED",
                    "Experimental abstention thresholds are not configured",
                    timing(embeddingDuration, searchDuration, rerankDuration, null, started));
        }
        List<PreferenceMemoryMatch> kept = CombinedAbstentionFilter.apply(
                forRerank, scores, maxDistance, minScore, boundedLimit);
        abstentionDuration = Duration.between(acceptStart, Instant.now());
        RetrievalTiming timing = timing(
                embeddingDuration, searchDuration, rerankDuration, abstentionDuration, started);
        return kept.isEmpty()
                ? PreferenceRetrievalResult.none(strategyId, timing)
                : PreferenceRetrievalResult.found(strategyId, kept, timing);
    }

    private PreferenceRetrievalResult embeddingOnlyFallback(
            List<PreferenceMemoryMatch> candidates,
            int boundedLimit,
            String strategyId,
            Instant started,
            Duration embeddingDuration,
            Duration searchDuration) {
        Instant acceptStart = Instant.now();
        List<PreferenceMemoryMatch> filtered = CosineDistanceFilter.apply(
                candidates, settings.maxCosineDistance());
        List<PreferenceMemoryMatch> kept = filtered.size() <= boundedLimit
                ? filtered
                : filtered.subList(0, boundedLimit);
        Duration abstentionDuration = Duration.between(acceptStart, Instant.now());
        RetrievalTiming timing = timing(embeddingDuration, searchDuration, null, abstentionDuration, started);
        return kept.isEmpty()
                ? PreferenceRetrievalResult.none(strategyId, timing)
                : PreferenceRetrievalResult.found(strategyId, kept, timing);
    }

    private PreferenceRetrievalResult unavailable(
            String strategyId, String code, String message, RetrievalTiming timing) {
        PreferenceRetrievalResult result = PreferenceRetrievalResult.unavailable(strategyId, code, message, timing);
        return complete(result, null, 0);
    }

    private PreferenceRetrievalResult complete(
            PreferenceRetrievalResult result, UserId userId, int candidateCount) {
        metrics.recordRetrieval(result.strategyId(), result.status(), result.timing().total());
        if (result.status() == PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE) {
            log.warn("Preference retrieval unavailable: strategy={} code={} totalMs={}",
                    result.strategyId(), result.failureCode(), result.timing().total().toMillis());
        } else if (userId != null) {
            log.info("Preference retrieval completed: strategy={} userId={} status={} candidates={} accepted={} totalMs={}",
                    result.strategyId(),
                    userId.value(),
                    result.status(),
                    candidateCount,
                    result.matches().size(),
                    result.timing().total().toMillis());
        }
        return result;
    }

    private static <T> T runWithinDeadline(Instant deadline, String stage, Supplier<T> action) {
        ensureDeadline(deadline, stage);
        long remainingMs = Duration.between(Instant.now(), deadline).toMillis();
        if (remainingMs <= 0) {
            throw new OverallTimeoutException(stage);
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        Thread worker = Thread.ofVirtual().name("preference-retrieval-" + stage).unstarted(() -> {
            try {
                future.complete(action.get());
            } catch (Throwable ex) {
                future.completeExceptionally(ex);
            }
        });
        worker.start();
        try {
            return future.get(remainingMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            worker.interrupt();
            future.cancel(true);
            throw new OverallTimeoutException(stage);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            worker.interrupt();
            throw new OverallTimeoutException(stage);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Preference retrieval stage failed", cause);
        }
    }

    private static void ensureDeadline(Instant deadline, String stage) {
        if (Instant.now().isAfter(deadline)) {
            throw new OverallTimeoutException(stage);
        }
    }

    private static final class OverallTimeoutException extends RuntimeException {
        private OverallTimeoutException(String stage) {
            super(stage);
        }
    }

    private static RetrievalTiming timing(
            Duration embedding,
            Duration vectorSearch,
            Duration rerank,
            Duration abstention,
            Instant started) {
        return new RetrievalTiming(
                embedding, vectorSearch, rerank, abstention, Duration.between(started, Instant.now()));
    }

    private static String safeCode(String code, String fallback) {
        return code == null || code.isBlank() ? fallback : code;
    }

    private static String requireQuery(String query) {
        if (query == null || query.isBlank()) {
            throw new ValidationException("query", "must not be blank");
        }
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new ValidationException("query", "must be at most " + MAX_QUERY_LENGTH + " characters");
        }
        return query;
    }

    private static int requireLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ValidationException("limit", "must be between 1 and " + MAX_LIMIT);
        }
        return limit;
    }

    private enum NoOpRetrievalMetrics implements PreferenceRetrievalMetricsPort {
        INSTANCE;

        @Override
        public void recordRetrieval(String strategyId, PreferenceRetrievalStatus status, Duration total) {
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
