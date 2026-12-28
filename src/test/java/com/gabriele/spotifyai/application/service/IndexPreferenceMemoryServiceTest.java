package com.gabriele.spotifyai.application.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gabriele.spotifyai.application.dto.result.PreferenceIndexingOutcome;
import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryIndexPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.PreferenceContentHasher;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.InMemoryPreferenceMemoryRepositoryAdapter;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("IndexPreferenceMemoryService")
class IndexPreferenceMemoryServiceTest {

    private static final String ATMOSPHERIC = "I enjoy atmospheric music.";
    private static final String EXERCISE = "I prefer energetic music when exercising.";
    private static final String MODEL = "text-embedding-3-small";

    private final UserId alice = UserId.generate();

    private InMemoryPreferenceMemoryRepositoryAdapter memories;
    private RecordingEmbedding embedding;
    private RecordingIndex index;
    private IndexPreferenceMemoryService service;

    @BeforeEach
    void setUp() {
        memories = new InMemoryPreferenceMemoryRepositoryAdapter();
        embedding = new RecordingEmbedding();
        index = new RecordingIndex();
        service = new IndexPreferenceMemoryService(memories, embedding, index, retryPolicy(), Clock.systemUTC());
    }

    @Test
    @DisplayName("shouldIndexAConfirmedMemoryAndStoreItsHash")
    void shouldIndexAConfirmedMemoryAndStoreItsHash() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));

        PreferenceIndexingOutcome outcome = service.index(memory.getId());

        assertThat(outcome).isEqualTo(PreferenceIndexingOutcome.INDEXED);
        assertThat(embedding.texts).containsExactly(ATMOSPHERIC);
        assertThat(index.calls).isEqualTo(1);
        assertThat(index.memoryId).isEqualTo(memory.getId());
        assertThat(index.owner).isEqualTo(alice);
        assertThat(index.vector).isEqualTo(embedding.vector);
        assertThat(index.contentHash).isEqualTo(sha256(ATMOSPHERIC)).hasSize(64);
        assertThat(storedStatus(memory)).isEqualTo(IndexingStatus.INDEXED);
    }

    @Test
    @DisplayName("shouldIndexAConfirmedOnboardingMemory")
    void shouldIndexAConfirmedOnboardingMemory() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));

        service.index(memory.getId());

        assertThat(memory.getOrigin()).isEqualTo(PreferenceOrigin.ONBOARDING);
        assertThat(embedding.texts).containsExactly(ATMOSPHERIC);
        assertThat(storedStatus(memory)).isEqualTo(IndexingStatus.INDEXED);
    }

    @Test
    @DisplayName("shouldIndexAConfirmedFeedbackSuggestion")
    void shouldIndexAConfirmedFeedbackSuggestion() {
        PreferenceMemory pending = stored(PreferenceMemory.suggestedFromFeedback(alice, EXERCISE));
        assertThat(memories.updateFromPending(pending.confirm())).isTrue();

        service.index(pending.getId());

        PreferenceMemory confirmed = memories.findById(pending.getId()).orElseThrow();
        assertThat(confirmed.getOrigin()).isEqualTo(PreferenceOrigin.EXPLICIT_FEEDBACK);
        assertThat(embedding.texts).containsExactly(EXERCISE);
        assertThat(index.owner).isEqualTo(alice);
        assertThat(index.memoryId).isEqualTo(pending.getId());
        assertThat(confirmed.getIndexingStatus()).isEqualTo(IndexingStatus.INDEXED);
    }

    @Test
    @DisplayName("shouldNotIndexAPendingSuggestion")
    void shouldNotIndexAPendingSuggestion() {
        PreferenceMemory pending = stored(PreferenceMemory.suggestedFromFeedback(alice, EXERCISE));

        PreferenceIndexingOutcome outcome = service.index(pending.getId());

        assertThat(outcome).isEqualTo(PreferenceIndexingOutcome.NOT_ELIGIBLE);
        assertThat(embedding.texts).isEmpty();
        assertThat(index.calls).isZero();
        assertThat(storedStatus(pending)).isEqualTo(IndexingStatus.NOT_APPLICABLE);
    }

    @Test
    @DisplayName("shouldNotIndexARejectedMemory")
    void shouldNotIndexARejectedMemory() {
        PreferenceMemory pending = stored(PreferenceMemory.suggestedFromFeedback(alice, EXERCISE));
        assertThat(memories.updateFromPending(pending.reject())).isTrue();

        PreferenceIndexingOutcome outcome = service.index(pending.getId());

        assertThat(outcome).isEqualTo(PreferenceIndexingOutcome.NOT_ELIGIBLE);
        assertThat(embedding.texts).isEmpty();
        assertThat(index.calls).isZero();
        assertThat(storedStatus(pending)).isEqualTo(IndexingStatus.NOT_APPLICABLE);
    }

    @Test
    @DisplayName("shouldNotRetryAFailedMemory")
    void shouldNotRetryAFailedMemory() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.markIndexingFailed(memory.getId(), "PROVIDER_UNAVAILABLE", null)).isTrue();

        PreferenceIndexingOutcome outcome = service.index(memory.getId());

        assertThat(outcome).isEqualTo(PreferenceIndexingOutcome.NOT_ELIGIBLE);
        assertThat(embedding.texts).isEmpty();
        assertThat(index.calls).isZero();
        assertThat(storedStatus(memory)).isEqualTo(IndexingStatus.FAILED);
    }

    @Test
    @DisplayName("shouldNotEmbedAMemoryThatIsAlreadyIndexed")
    void shouldNotEmbedAMemoryThatIsAlreadyIndexed() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.markIndexed(memory.getId())).isTrue();

        PreferenceIndexingOutcome outcome = service.index(memory.getId());

        assertThat(outcome).isEqualTo(PreferenceIndexingOutcome.ALREADY_INDEXED);
        assertThat(embedding.texts).isEmpty();
        assertThat(index.calls).isZero();
    }

    @Test
    @DisplayName("shouldLetOnlyOneConcurrentCallClaimTheMemory")
    void shouldLetOnlyOneConcurrentCallClaimTheMemory() throws Exception {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        embedding.gate = () -> {
            claimed.countDown();
            assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<PreferenceIndexingOutcome> first = pool.submit(() -> service.index(memory.getId()));
            assertThat(claimed.await(5, TimeUnit.SECONDS)).isTrue();
            Future<PreferenceIndexingOutcome> second = pool.submit(() -> service.index(memory.getId()));

            assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo(PreferenceIndexingOutcome.ALREADY_PROCESSING);
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(PreferenceIndexingOutcome.INDEXED);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }

        assertThat(embedding.texts).containsExactly(ATMOSPHERIC);
        assertThat(index.calls).isEqualTo(1);
        assertThat(storedStatus(memory)).isEqualTo(IndexingStatus.INDEXED);
    }

    @Test
    @DisplayName("shouldMarkTheMemoryFailedWhenEmbeddingFails")
    void shouldMarkTheMemoryFailedWhenEmbeddingFails() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));
        embedding.failure = PreferenceEmbeddingException.transientFailure(
                "PROVIDER_UNAVAILABLE", "Embedding provider could not be reached");

        assertThatThrownBy(() -> service.index(memory.getId()))
                .isSameAs(embedding.failure);
        assertThat(index.calls).isZero();
        assertThat(storedStatus(memory)).isEqualTo(IndexingStatus.FAILED);
    }

    @Test
    @DisplayName("shouldMarkTheMemoryFailedWhenTheVectorCannotBeStored")
    void shouldMarkTheMemoryFailedWhenTheVectorCannotBeStored() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));
        index.failure = new DataIntegrityViolationException("index write rejected");

        assertThatThrownBy(() -> service.index(memory.getId()))
                .isSameAs(index.failure);
        assertThat(storedStatus(memory)).isEqualTo(IndexingStatus.FAILED);
        assertThat(storedStatus(memory)).isNotEqualTo(IndexingStatus.INDEXED);
    }

    @Test
    @DisplayName("shouldIndexTheDimensionReturnedByTheProvider")
    void shouldIndexTheDimensionReturnedByTheProvider() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));
        float[] values = new float[1024];
        values[0] = 0.5f;
        embedding.vector = EmbeddingVector.of("bge-m3", values, 1024);

        assertThat(service.index(memory.getId())).isEqualTo(PreferenceIndexingOutcome.INDEXED);
        assertThat(index.calls).isEqualTo(1);
        assertThat(index.vector.dimensions()).isEqualTo(1024);
        assertThat(index.vector.model()).isEqualTo("bge-m3");
        assertThat(storedStatus(memory)).isEqualTo(IndexingStatus.INDEXED);
    }

    @Test
    @DisplayName("shouldHashCanonicalTextAsLowercaseSha256")
    void shouldHashCanonicalTextAsLowercaseSha256() {
        assertThat(PreferenceContentHasher.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    @DisplayName("shouldNotLogPreferenceTextWhenIndexingFails")
    void shouldNotLogPreferenceTextWhenIndexingFails() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));
        embedding.failure = PreferenceEmbeddingException.permanent("INVALID_RESPONSE", "Embedding provider returned an empty vector");
        Logger logger = (Logger) LoggerFactory.getLogger(IndexPreferenceMemoryService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatThrownBy(() -> service.index(memory.getId())).isSameAs(embedding.failure);
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).isNotEmpty();
        assertThat(appender.list).allSatisfy(event ->
                assertThat(event.getFormattedMessage()).doesNotContain(ATMOSPHERIC));
    }

    @Test
    @DisplayName("shouldReportAMissingMemory")
    void shouldReportAMissingMemory() {
        assertThat(service.index(PreferenceMemoryId.generate())).isEqualTo(PreferenceIndexingOutcome.NOT_FOUND);
        assertThat(embedding.texts).isEmpty();
    }

    @Test
    @DisplayName("shouldScheduleTheNextRetryWhenAttemptsRemain")
    void shouldScheduleTheNextRetryWhenAttemptsRemain() {
        Instant now = Instant.parse("2026-06-01T00:00:00Z");
        service = new IndexPreferenceMemoryService(
                memories, embedding, index, retryPolicy(), Clock.fixed(now, ZoneOffset.UTC));
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, ATMOSPHERIC));
        embedding.failure = PreferenceEmbeddingException.transientFailure(
                "PROVIDER_UNAVAILABLE", "Embedding provider could not be reached");

        assertThatThrownBy(() -> service.index(memory.getId())).isSameAs(embedding.failure);

        assertThat(storedStatus(memory)).isEqualTo(IndexingStatus.FAILED);
        assertThat(memories.scheduledRetryAt(memory.getId())).isEqualTo(now.plus(Duration.ofSeconds(30)));
    }

    private static IndexingRetryPolicy retryPolicy() {
        return new IndexingRetryPolicy(3, Duration.ofSeconds(30), Duration.ofMinutes(10));
    }

    private PreferenceMemory stored(PreferenceMemory memory) {
        return memories.insertAll(List.of(memory)).get(0);
    }

    private IndexingStatus storedStatus(PreferenceMemory memory) {
        return memories.findById(memory.getId()).orElseThrow().getIndexingStatus();
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(Character.forDigit((value >> 4) & 0xf, 16));
                hex.append(Character.forDigit(value & 0xf, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static final class RecordingEmbedding implements PreferenceEmbeddingPort {
        private final List<String> texts = new ArrayList<>();
        private EmbeddingVector vector = vectorOf(0.25f);
        private RuntimeException failure;
        private Gate gate = () -> { };

        @Override
        public EmbeddingVector embed(String text) {
            texts.add(text);
            try {
                gate.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Indexing was interrupted", ex);
            }
            if (failure != null) {
                throw failure;
            }
            return vector;
        }
    }

    private static EmbeddingVector vectorOf(float first) {
        float[] values = new float[1536];
        values[0] = first;
        return EmbeddingVector.of(MODEL, values, 1536);
    }

    private static final class RecordingIndex implements PreferenceMemoryIndexPort {
        private int calls;
        private PreferenceMemoryId memoryId;
        private UserId owner;
        private EmbeddingVector vector;
        private String contentHash;
        private RuntimeException failure;

        @Override
        public void upsert(PreferenceMemoryId memoryId, UserId owner, EmbeddingVector vector, String contentHash) {
            calls++;
            this.memoryId = memoryId;
            this.owner = owner;
            this.vector = vector;
            this.contentHash = contentHash;
            if (failure != null) {
                throw failure;
            }
        }
    }

    @FunctionalInterface
    private interface Gate {
        void await() throws InterruptedException;
    }
}
