package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalResult;
import com.gabriele.spotifyai.application.dto.result.PreferenceRetrievalStatus;
import com.gabriele.spotifyai.application.port.in.IndexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryIndexPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRerankerPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemorySearchPort;
import com.gabriele.spotifyai.application.port.out.PreferenceRetrievalAvailabilityPort;
import com.gabriele.spotifyai.application.port.out.PreferenceRetrievalMetricsPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.RerankCandidate;
import com.gabriele.spotifyai.application.preference.RerankedMemory;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings.FallbackPolicy;
import com.gabriele.spotifyai.application.preference.RetrievalStrategyId;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import com.gabriele.spotifyai.shared.exception.PreferenceRerankException;
import com.gabriele.spotifyai.shared.exception.RetrievalUnavailableException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("SearchPreferenceMemoriesService")
class SearchPreferenceMemoriesServiceTest {

    private final UserId alice = UserId.generate();
    private final UserId bob = UserId.generate();

    private CurrentUserPort currentUserPort;
    private PreferenceRetrievalAvailabilityPort availability;
    private PreferenceEmbeddingPort embeddingPort;
    private PreferenceMemorySearchPort searchPort;
    private PreferenceMemoryRerankerPort reranker;
    private PreferenceRetrievalMetricsPort metrics;
    private SearchPreferenceMemoriesService service;

    @BeforeEach
    void setUp() {
        currentUserPort = mock(CurrentUserPort.class);
        availability = mock(PreferenceRetrievalAvailabilityPort.class);
        embeddingPort = mock(PreferenceEmbeddingPort.class);
        searchPort = mock(PreferenceMemorySearchPort.class);
        reranker = mock(PreferenceMemoryRerankerPort.class);
        metrics = mock(PreferenceRetrievalMetricsPort.class);
        service = new SearchPreferenceMemoriesService(
                currentUserPort,
                availability,
                embeddingPort,
                searchPort,
                RetrievalRuntimeSettings.embeddingOnly(null),
                metrics,
                Optional.empty());
        when(availability.canSearch()).thenReturn(true);
        when(currentUserPort.getCurrentUserId()).thenReturn(alice);
    }

    @Test
    @DisplayName("shouldEmbedTheQueryAndSearchAsTheAuthenticatedUser")
    void shouldEmbedTheQueryAndSearchAsTheAuthenticatedUser() {
        EmbeddingVector vector = vector();
        PreferenceMemoryMatch match = new PreferenceMemoryMatch(
                PreferenceMemoryId.generate(), "I prefer energetic music when exercising.",
                PreferenceOrigin.EXPLICIT_FEEDBACK, 0.12d);
        when(embeddingPort.embed("energetic music")).thenReturn(vector);
        when(searchPort.search(alice, vector, 2)).thenReturn(List.of(match));

        List<PreferenceMemoryMatch> results = service.search("energetic music", 2);

        assertThat(results).containsExactly(match);
        assertThat(vector.model()).isEqualTo("text-embedding-3-small");
        verify(embeddingPort).embed("energetic music");
        verify(searchPort).search(alice, vector, 2);
    }

    @Test
    @DisplayName("shouldReturnFoundAndNoRelevantThroughRetrieve")
    void shouldReturnFoundAndNoRelevantThroughRetrieve() {
        EmbeddingVector vector = vector();
        PreferenceMemoryMatch match = match(0.12d);
        when(embeddingPort.embed("energetic music")).thenReturn(vector);
        when(searchPort.search(alice, vector, 5)).thenReturn(List.of(match));

        PreferenceRetrievalResult found = service.retrieve("energetic music", null);
        assertThat(found.status()).isEqualTo(PreferenceRetrievalStatus.FOUND);
        assertThat(found.strategyId()).isEqualTo("embedding-only-v1");
        assertThat(found.matches()).containsExactly(match);
        assertThat(found.timing().total()).isNotNull();

        when(searchPort.search(alice, vector, 5)).thenReturn(List.of());
        PreferenceRetrievalResult none = service.retrieve("energetic music", null);
        assertThat(none.status()).isEqualTo(PreferenceRetrievalStatus.NO_RELEVANT_PREFERENCES);
        assertThat(none.matches()).isEmpty();
    }

    @Test
    @DisplayName("shouldUseTheDefaultLimitAndReturnAnEmptyList")
    void shouldUseTheDefaultLimitAndReturnAnEmptyList() {
        EmbeddingVector vector = vector();
        when(embeddingPort.embed("quiet piano")).thenReturn(vector);
        when(searchPort.search(alice, vector, SearchPreferenceMemoriesService.DEFAULT_LIMIT)).thenReturn(List.of());

        assertThat(service.search("quiet piano", null)).isEmpty();
        verify(searchPort).search(alice, vector, 5);
    }

    @Test
    @DisplayName("shouldRejectInvalidInputBeforeCallingTheEmbeddingProvider")
    void shouldRejectInvalidInputBeforeCallingTheEmbeddingProvider() {
        assertThatThrownBy(() -> service.search("   ", 5)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.search("a".repeat(501), 5)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.search("energetic music", 0)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.search("energetic music", 11)).isInstanceOf(ValidationException.class);
        verifyNoInteractions(embeddingPort, searchPort);
    }

    @Test
    @DisplayName("shouldNotPersistTheQueryOrDependOnIndexingOrSpotify")
    void shouldNotPersistTheQueryOrDependOnIndexingOrSpotify() {
        assertThat(Arrays.stream(SearchPreferenceMemoriesService.class.getDeclaredFields()).map(Field::getType))
                .doesNotContain(
                        PreferenceMemoryRepositoryPort.class,
                        PreferenceMemoryIndexPort.class,
                        IndexPreferenceMemoryUseCase.class)
                .allMatch(type -> !type.getName().contains("Spotify"));
        assertThat(Arrays.stream(SearchPreferenceMemoriesService.class.getDeclaredFields())
                .filter(field -> field.getType().equals(PreferenceMemoryRerankerPort.class))
                .count()).isZero();
    }

    @Test
    @DisplayName("shouldKeepNearerMemoriesAndTheOriginalOrderWhenACutoffIsSet")
    void shouldKeepNearerMemoriesAndTheOriginalOrderWhenACutoffIsSet() {
        EmbeddingVector vector = vector();
        PreferenceMemoryMatch close = match(0.10d);
        PreferenceMemoryMatch far = match(0.50d);
        PreferenceMemoryMatch exact = match(0.40d);
        when(embeddingPort.embed("energetic music")).thenReturn(vector);
        when(searchPort.search(alice, vector, 5)).thenReturn(List.of(close, far, exact));
        service = new SearchPreferenceMemoriesService(
                currentUserPort, availability, embeddingPort, searchPort,
                RetrievalRuntimeSettings.embeddingOnly(0.40d));

        assertThat(service.search("energetic music", null)).containsExactly(close, exact);
        verify(searchPort).search(alice, vector, 5);
    }

    @Test
    @DisplayName("shouldReturnNoMemoriesWhenEveryDistanceIsBeyondTheCutoff")
    void shouldReturnNoMemoriesWhenEveryDistanceIsBeyondTheCutoff() {
        EmbeddingVector vector = vector();
        when(embeddingPort.embed("quiet piano")).thenReturn(vector);
        when(searchPort.search(alice, vector, 5)).thenReturn(List.of(match(0.80d), match(1.20d)));
        service = new SearchPreferenceMemoriesService(
                currentUserPort, availability, embeddingPort, searchPort,
                RetrievalRuntimeSettings.embeddingOnly(0.40d));

        PreferenceRetrievalResult result = service.retrieve("quiet piano", null);
        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.NO_RELEVANT_PREFERENCES);
        assertThat(service.search("quiet piano", null)).isEmpty();
    }

    @Test
    @DisplayName("shouldRefuseSearchWhenRetrievalIsDisabled")
    void shouldRefuseSearchWhenRetrievalIsDisabled() {
        when(availability.canSearch()).thenReturn(false);

        PreferenceRetrievalResult result = service.retrieve("energetic music", 5);
        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE);
        assertThat(result.failureCode()).isEqualTo("RETRIEVAL_UNAVAILABLE");
        assertThatThrownBy(() -> service.search("energetic music", 5))
                .isInstanceOf(RetrievalUnavailableException.class);
        verifyNoInteractions(embeddingPort, searchPort, currentUserPort);
    }

    @Test
    @DisplayName("shouldMarkEmbeddingFailuresAsUnavailableNotEmpty")
    void shouldMarkEmbeddingFailuresAsUnavailableNotEmpty() {
        when(embeddingPort.embed("energetic music"))
                .thenThrow(PreferenceEmbeddingException.transientFailure("TIMEOUT", "Ollama did not respond in time"));

        PreferenceRetrievalResult result = service.retrieve("energetic music", 5);
        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE);
        assertThat(result.failureCode()).isEqualTo("TIMEOUT");
        assertThat(result.matches()).isEmpty();
        verifyNoInteractions(searchPort);
    }

    @Test
    @DisplayName("shouldReturnOverallTimeoutWhenASlowEmbeddingCallExceedsTheDeadline")
    void shouldReturnOverallTimeoutWhenASlowEmbeddingCallExceedsTheDeadline() {
        RetrievalRuntimeSettings settings = new RetrievalRuntimeSettings(
                RetrievalStrategyId.EMBEDDING_ONLY_V1,
                Duration.ofMillis(40),
                FallbackPolicy.NONE,
                null,
                null,
                null,
                24,
                false);
        service = new SearchPreferenceMemoriesService(
                currentUserPort, availability, embeddingPort, searchPort, settings, metrics, Optional.empty());
        when(embeddingPort.embed("energetic music")).thenAnswer(invocation -> {
            Thread.sleep(400);
            return vector();
        });

        Instant started = Instant.now();
        PreferenceRetrievalResult result = service.retrieve("energetic music", 5);
        Duration elapsed = Duration.between(started, Instant.now());

        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE);
        assertThat(result.failureCode()).isEqualTo("OVERALL_TIMEOUT");
        assertThat(elapsed).isLessThan(Duration.ofMillis(200));
        verifyNoInteractions(searchPort);
    }

    @Test
    @DisplayName("shouldReturnOverallTimeoutWhenASlowVectorSearchExceedsTheDeadline")
    void shouldReturnOverallTimeoutWhenASlowVectorSearchExceedsTheDeadline() {
        RetrievalRuntimeSettings settings = new RetrievalRuntimeSettings(
                RetrievalStrategyId.EMBEDDING_ONLY_V1,
                Duration.ofMillis(40),
                FallbackPolicy.NONE,
                null,
                null,
                null,
                24,
                false);
        service = new SearchPreferenceMemoriesService(
                currentUserPort, availability, embeddingPort, searchPort, settings, metrics, Optional.empty());
        EmbeddingVector vector = vector();
        when(embeddingPort.embed("energetic music")).thenReturn(vector);
        when(searchPort.search(alice, vector, 5)).thenAnswer(invocation -> {
            Thread.sleep(400);
            return List.of(match(0.10d));
        });

        Instant started = Instant.now();
        PreferenceRetrievalResult result = service.retrieve("energetic music", 5);
        Duration elapsed = Duration.between(started, Instant.now());

        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE);
        assertThat(result.failureCode()).isEqualTo("OVERALL_TIMEOUT");
        assertThat(result.matches()).isEmpty();
        assertThat(elapsed).isLessThan(Duration.ofMillis(200));
    }

    @Test
    @DisplayName("shouldMarkDatabaseFailuresAsUnavailable")
    void shouldMarkDatabaseFailuresAsUnavailable() {
        EmbeddingVector vector = vector();
        when(embeddingPort.embed("energetic music")).thenReturn(vector);
        when(searchPort.search(alice, vector, 5)).thenThrow(new IllegalStateException("db down"));

        PreferenceRetrievalResult result = service.retrieve("energetic music", 5);
        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE);
        assertThat(result.failureCode()).isEqualTo("DATABASE_UNAVAILABLE");
    }

    @Test
    @DisplayName("shouldRequireRerankerForExperimentalStrategyWithoutSilentDegradation")
    void shouldRequireRerankerForExperimentalStrategyWithoutSilentDegradation() {
        service = experimentalService(FallbackPolicy.NONE, Optional.empty());
        EmbeddingVector vector = vector();
        when(embeddingPort.embed("energetic music")).thenReturn(vector);
        when(searchPort.search(eq(alice), eq(vector), anyInt())).thenReturn(List.of(match(0.10d)));

        PreferenceRetrievalResult result = service.retrieve("energetic music", 5);
        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.RETRIEVAL_UNAVAILABLE);
        assertThat(result.failureCode()).isEqualTo("RERANKER_UNAVAILABLE");
    }

    @Test
    @DisplayName("shouldUseExplicitEmbeddingOnlyFallbackWhenConfigured")
    void shouldUseExplicitEmbeddingOnlyFallbackWhenConfigured() {
        service = experimentalService(FallbackPolicy.EMBEDDING_ONLY, Optional.of(reranker));
        EmbeddingVector vector = vector();
        PreferenceMemoryMatch close = match(0.10d);
        when(embeddingPort.embed("energetic music")).thenReturn(vector);
        when(searchPort.search(eq(alice), eq(vector), anyInt())).thenReturn(List.of(close));
        when(reranker.rerank(eq("energetic music"), anyList()))
                .thenThrow(PreferenceRerankException.transientFailure("TIMEOUT", "rerank timeout"));

        PreferenceRetrievalResult result = service.retrieve("energetic music", 5);
        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.FOUND);
        assertThat(result.matches()).containsExactly(close);
        verify(metrics).recordFallback("embedding-reranker-abstention-v1");
    }

    @Test
    @DisplayName("shouldApplyCombinedAbstentionWhenRerankerSucceeds")
    void shouldApplyCombinedAbstentionWhenRerankerSucceeds() {
        service = experimentalService(FallbackPolicy.NONE, Optional.of(reranker));
        EmbeddingVector vector = vector();
        PreferenceMemoryMatch keep = match(0.10d);
        PreferenceMemoryMatch drop = match(0.15d);
        when(embeddingPort.embed("energetic music")).thenReturn(vector);
        when(searchPort.search(eq(alice), eq(vector), anyInt())).thenReturn(List.of(keep, drop));
        when(reranker.rerank(eq("energetic music"), anyList())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            List<RerankCandidate> candidates = invocation.getArgument(1);
            return List.of(
                    new RerankedMemory(candidates.get(0).memoryId(), 0.50d, 1),
                    new RerankedMemory(candidates.get(1).memoryId(), -1.0d, 2));
        });

        PreferenceRetrievalResult result = service.retrieve("energetic music", 5);
        assertThat(result.status()).isEqualTo(PreferenceRetrievalStatus.FOUND);
        assertThat(result.matches()).containsExactly(keep);
    }

    @Test
    @DisplayName("shouldIsolateConcurrentUsers")
    void shouldIsolateConcurrentUsers() throws Exception {
        EmbeddingVector vector = vector();
        PreferenceMemoryMatch aliceMatch = match(0.11d);
        PreferenceMemoryMatch bobMatch = match(0.12d);
        CurrentUserPort aliceUser = mock(CurrentUserPort.class);
        CurrentUserPort bobUser = mock(CurrentUserPort.class);
        when(aliceUser.getCurrentUserId()).thenReturn(alice);
        when(bobUser.getCurrentUserId()).thenReturn(bob);
        when(embeddingPort.embed(any())).thenReturn(vector);
        when(searchPort.search(eq(alice), eq(vector), anyInt())).thenReturn(List.of(aliceMatch));
        when(searchPort.search(eq(bob), eq(vector), anyInt())).thenReturn(List.of(bobMatch));

        SearchPreferenceMemoriesService aliceService = new SearchPreferenceMemoriesService(
                aliceUser, availability, embeddingPort, searchPort,
                RetrievalRuntimeSettings.embeddingOnly(null), metrics, Optional.empty());
        SearchPreferenceMemoriesService bobService = new SearchPreferenceMemoriesService(
                bobUser, availability, embeddingPort, searchPort,
                RetrievalRuntimeSettings.embeddingOnly(null), metrics, Optional.empty());

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<PreferenceRetrievalResult> aliceFuture = pool.submit(() -> {
                start.await(2, TimeUnit.SECONDS);
                return aliceService.retrieve("q-a", 5);
            });
            Future<PreferenceRetrievalResult> bobFuture = pool.submit(() -> {
                start.await(2, TimeUnit.SECONDS);
                return bobService.retrieve("q-b", 5);
            });
            start.countDown();
            PreferenceRetrievalResult aliceResult = aliceFuture.get(5, TimeUnit.SECONDS);
            PreferenceRetrievalResult bobResult = bobFuture.get(5, TimeUnit.SECONDS);
            assertThat(aliceResult.matches()).containsExactly(aliceMatch);
            assertThat(bobResult.matches()).containsExactly(bobMatch);
            assertThat(aliceResult.matches()).doesNotContain(bobMatch);
            assertThat(bobResult.matches()).doesNotContain(aliceMatch);
        } finally {
            pool.shutdownNow();
        }
    }

    private SearchPreferenceMemoriesService experimentalService(
            FallbackPolicy fallback, Optional<PreferenceMemoryRerankerPort> rerankerPort) {
        RetrievalRuntimeSettings settings = new RetrievalRuntimeSettings(
                RetrievalStrategyId.EMBEDDING_RERANKER_ABSTENTION_V1,
                Duration.ofSeconds(20),
                fallback,
                0.40d,
                0.40d,
                0.0d,
                24,
                true);
        return new SearchPreferenceMemoriesService(
                currentUserPort, availability, embeddingPort, searchPort, settings, metrics, rerankerPort);
    }

    private static PreferenceMemoryMatch match(double distance) {
        return new PreferenceMemoryMatch(
                PreferenceMemoryId.generate(), "I prefer energetic music when exercising.",
                PreferenceOrigin.EXPLICIT_FEEDBACK, distance);
    }

    private static EmbeddingVector vector() {
        float[] values = new float[1536];
        values[0] = 1f;
        return EmbeddingVector.of("text-embedding-3-small", values, 1536);
    }
}
