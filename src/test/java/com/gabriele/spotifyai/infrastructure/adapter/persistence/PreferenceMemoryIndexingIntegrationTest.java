package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.port.out.PreferenceIndexingQueuePort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.PreferenceContentHasher;
import com.gabriele.spotifyai.application.service.IndexPreferenceMemoryService;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.shared.DomainId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.PreferencePersistenceMapper;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Claim and indexing lifecycle against PostgreSQL. The embedding provider is a
 * deterministic stand-in, so this test never calls OpenAI.
 */
@Import({
        PreferenceMemoryRepositoryAdapter.class,
        PreferencePersistenceMapper.class,
        PgVectorPreferenceMemoryIndexAdapter.class,
        PreferenceIndexingQueueAdapter.class
})
@TestPropertySource(properties = "app.preferences.indexing.claim-tests=true")
@DisplayName("Preference memory indexing")
class PreferenceMemoryIndexingIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final String TEXT = "I enjoy atmospheric music.";
    private static final String MODEL = "text-embedding-3-small";

    @Autowired
    private PreferenceMemoryRepositoryAdapter memories;

    @Autowired
    private PreferenceIndexingQueuePort queue;

    @Autowired
    private PgVectorPreferenceMemoryIndexAdapter index;

    @Autowired
    private com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private IndexPreferenceMemoryService service;
    private ScriptedEmbedding embedding;

    @BeforeEach
    void setUp() {
        embedding = new ScriptedEmbedding();
        service = new IndexPreferenceMemoryService(
                memories, embedding, index,
                new IndexingRetryPolicy(3, Duration.ofSeconds(30), Duration.ofMinutes(10)),
                Clock.systemUTC());
    }

    @Test
    @DisplayName("shouldClaimAPendingMemoryOnceAndRecordTheAttempt")
    void shouldClaimAPendingMemoryOnceAndRecordTheAttempt() {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice);

        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.claimForIndexing(memory.getId())).isEmpty();

        IndexingRow row = indexingRow(memory.getId());
        assertThat(row.status()).isEqualTo(IndexingStatus.PROCESSING.name());
        assertThat(row.attempts()).isEqualTo(1);
        assertThat(row.processingStartedAt()).isNotNull();
        assertThat(row.nextRetryAt()).isNull();
        assertThat(row.indexedAt()).isNull();
        assertThat(row.errorCode()).isNull();
    }

    @Test
    @DisplayName("shouldPersistIndexedAndFailedLifecycleColumns")
    void shouldPersistIndexedAndFailedLifecycleColumns() {
        UserId alice = persistedUser();
        PreferenceMemory indexed = confirmed(alice);
        assertThat(memories.claimForIndexing(indexed.getId())).isPresent();
        assertThat(memories.markIndexed(indexed.getId())).isTrue();

        IndexingRow indexedRow = indexingRow(indexed.getId());
        assertThat(indexedRow.status()).isEqualTo(IndexingStatus.INDEXED.name());
        assertThat(indexedRow.indexedAt()).isNotNull();
        assertThat(indexedRow.processingStartedAt()).isNull();
        assertThat(indexedRow.attempts()).isEqualTo(1);

        PreferenceMemory failed = confirmed(alice, "I prefer energetic music when exercising.");
        assertThat(memories.claimForIndexing(failed.getId())).isPresent();
        assertThat(memories.markIndexingFailed(failed.getId(), "PROVIDER_UNAVAILABLE", null)).isTrue();
        assertThat(memories.markIndexed(failed.getId())).isFalse();

        IndexingRow failedRow = indexingRow(failed.getId());
        assertThat(failedRow.status()).isEqualTo(IndexingStatus.FAILED.name());
        assertThat(failedRow.errorCode()).isEqualTo("PROVIDER_UNAVAILABLE");
        assertThat(failedRow.attempts()).isEqualTo(1);
        assertThat(failedRow.nextRetryAt()).isNull();
        assertThat(failedRow.processingStartedAt()).isNull();
        assertThat(failedRow.indexedAt()).isNull();
    }

    @Test
    @DisplayName("shouldStoreTheVectorAndMarkTheMemoryIndexed")
    void shouldStoreTheVectorAndMarkTheMemoryIndexed() {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice);

        assertThat(service.index(memory.getId())).isEqualTo(
                com.gabriele.spotifyai.application.dto.result.PreferenceIndexingOutcome.INDEXED);

        assertThat(embedding.texts).containsExactly(TEXT);
        assertThat(indexingRow(memory.getId()).status()).isEqualTo(IndexingStatus.INDEXED.name());
        Integer embeddings = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memory_embeddings WHERE memory_id = ? AND user_id = ? AND content_hash = ?",
                Integer.class, memory.getId().value().value(), alice.value().value(), PreferenceContentHasher.sha256Hex(TEXT));
        assertThat(embeddings).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldMarkFailedAndStoreNoVectorWhenEmbeddingFails")
    void shouldMarkFailedAndStoreNoVectorWhenEmbeddingFails() {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice);
        embedding.failure = PreferenceEmbeddingException.transientFailure(
                "PROVIDER_UNAVAILABLE", "Embedding provider could not be reached");

        assertThatThrownBy(() -> service.index(memory.getId())).isSameAs(embedding.failure);

        assertThat(indexingRow(memory.getId()).status()).isEqualTo(IndexingStatus.FAILED.name());
        assertThat(indexingRow(memory.getId()).errorCode()).isEqualTo("PROVIDER_UNAVAILABLE");
        Integer embeddings = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memory_embeddings WHERE memory_id = ?",
                Integer.class, memory.getId().value().value());
        assertThat(embeddings).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("shouldAwardOneClaimWhenTwoCallersRace")
    void shouldAwardOneClaimWhenTwoCallersRace() throws Exception {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice);
        UUID memoryId = memory.getId().value().value();
        UUID userId = alice.value().value();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier start = new CyclicBarrier(2);
            AtomicInteger wins = new AtomicInteger();
            Future<?> first = pool.submit(claimOnce(memory.getId(), start, wins));
            Future<?> second = pool.submit(claimOnce(memory.getId(), start, wins));
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);

            assertThat(wins).hasValue(1);
            assertThat(indexingRow(memory.getId()).status()).isEqualTo(IndexingStatus.PROCESSING.name());
            assertThat(indexingRow(memory.getId()).attempts()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
            jdbc.update("DELETE FROM preference_memories WHERE id = ?", memoryId);
            jdbc.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @DisplayName("shouldDiscoverOnlyConfirmedPendingMemoriesOldestFirst")
    void shouldDiscoverOnlyConfirmedPendingMemoriesOldestFirst() {
        UserId alice = persistedUser();
        PreferenceMemory newer = confirmed(alice, "I prefer energetic music when exercising.");
        PreferenceMemory older = confirmed(alice);
        memories.insertAll(java.util.List.of(
                com.gabriele.spotifyai.domain.preference.PreferenceMemory.suggestedFromFeedback(alice, "Leave this pending.")));
        PreferenceMemory suggestion = memories.insertAll(java.util.List.of(
                com.gabriele.spotifyai.domain.preference.PreferenceMemory.suggestedFromFeedback(alice, "Still deciding."))).get(0);
        jdbc.update("UPDATE preference_memories SET created_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.parse("2020-01-01T00:00:00Z")), older.getId().value().value());
        jdbc.update("UPDATE preference_memories SET created_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.parse("2024-01-01T00:00:00Z")), newer.getId().value().value());
        memories.updateFromPending(suggestion.reject());
        PreferenceMemory indexed = confirmed(alice, "I like acoustic sets.");
        assertThat(memories.claimForIndexing(indexed.getId())).isPresent();
        assertThat(memories.markIndexed(indexed.getId())).isTrue();

        assertThat(queue.findPending(10)).containsExactly(older.getId(), newer.getId());
    }

    @Test
    @DisplayName("shouldRequeueOnlyADueFailureUnderTheAttemptLimit")
    void shouldRequeueOnlyADueFailureUnderTheAttemptLimit() {
        UserId alice = persistedUser();
        PreferenceMemory due = confirmed(alice);
        PreferenceMemory early = confirmed(alice, "I prefer energetic music when exercising.");
        PreferenceMemory exhausted = confirmed(alice, "I like acoustic sets.");
        Instant now = Instant.parse("2026-06-01T00:00:00Z");
        forceFailure(due.getId(), 1, now.minusSeconds(1));
        forceFailure(early.getId(), 1, now.plusSeconds(60));
        forceFailure(exhausted.getId(), 3, now.minusSeconds(1));

        assertThat(queue.findDueRetries(10, 3, now)).containsExactly(due.getId());
        assertThat(queue.requeue(early.getId(), 3, now)).isFalse();
        assertThat(queue.requeue(exhausted.getId(), 3, now)).isFalse();
        assertThat(queue.requeue(due.getId(), 3, now)).isTrue();
        assertThat(queue.requeue(due.getId(), 3, now)).isFalse();
        assertThat(indexingRow(due.getId()).status()).isEqualTo(IndexingStatus.PENDING.name());
        assertThat(indexingRow(due.getId()).attempts()).isEqualTo(1);
        assertThat(indexingRow(early.getId()).status()).isEqualTo(IndexingStatus.FAILED.name());
    }

    @Test
    @DisplayName("shouldRecoverOnlyAStaleProcessingClaim")
    void shouldRecoverOnlyAStaleProcessingClaim() {
        UserId alice = persistedUser();
        PreferenceMemory fresh = confirmed(alice);
        PreferenceMemory stale = confirmed(alice, "I prefer energetic music when exercising.");
        PreferenceMemory spent = confirmed(alice, "I like acoustic sets.");
        Instant now = Instant.parse("2026-06-01T00:10:00Z");
        Instant staleBefore = now.minus(Duration.ofMinutes(2));
        forceProcessing(fresh.getId(), 1, now.minusSeconds(30));
        forceProcessing(stale.getId(), 1, now.minus(Duration.ofMinutes(5)));
        forceProcessing(spent.getId(), 3, now.minus(Duration.ofMinutes(5)));

        assertThat(queue.findStaleProcessing(10, staleBefore)).extracting(claim -> claim.id())
                .containsExactlyInAnyOrder(stale.getId(), spent.getId());
        assertThat(queue.recoverStale(fresh.getId(), staleBefore, 1, now, now.plusSeconds(30), "PROCESSING_TIMEOUT"))
                .isFalse();
        assertThat(queue.recoverStale(stale.getId(), staleBefore, 1, now, now.plusSeconds(30), "PROCESSING_TIMEOUT"))
                .isTrue();
        assertThat(queue.recoverStale(spent.getId(), staleBefore, 3, now, null, "PROCESSING_TIMEOUT")).isTrue();

        assertThat(indexingRow(fresh.getId()).status()).isEqualTo(IndexingStatus.PROCESSING.name());
        IndexingRow recovered = indexingRow(stale.getId());
        assertThat(recovered.status()).isEqualTo(IndexingStatus.FAILED.name());
        assertThat(recovered.errorCode()).isEqualTo("PROCESSING_TIMEOUT");
        assertThat(recovered.nextRetryAt()).isEqualTo(now.plusSeconds(30));
        assertThat(indexingRow(spent.getId()).status()).isEqualTo(IndexingStatus.FAILED.name());
        assertThat(indexingRow(spent.getId()).nextRetryAt()).isNull();
        assertThat(queue.recoverStale(stale.getId(), staleBefore, 1, now, now.plusSeconds(30), "PROCESSING_TIMEOUT"))
                .isFalse();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("shouldLetOnlyOneCallerRequeueTheSameFailure")
    void shouldLetOnlyOneCallerRequeueTheSameFailure() throws Exception {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice);
        Instant now = Instant.parse("2026-06-01T00:00:00Z");
        forceFailure(memory.getId(), 1, now.minusSeconds(5));
        UUID memoryId = memory.getId().value().value();
        UUID userId = alice.value().value();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier start = new CyclicBarrier(2);
            AtomicInteger wins = new AtomicInteger();
            Future<?> first = pool.submit(requeueOnce(memory.getId(), now, start, wins));
            Future<?> second = pool.submit(requeueOnce(memory.getId(), now, start, wins));
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
            assertThat(wins).hasValue(1);
            assertThat(indexingRow(memory.getId()).status()).isEqualTo(IndexingStatus.PENDING.name());
        } finally {
            pool.shutdownNow();
            jdbc.update("DELETE FROM preference_memories WHERE id = ?", memoryId);
            jdbc.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("shouldLetOnlyOneCallerRecoverTheSameStaleClaim")
    void shouldLetOnlyOneCallerRecoverTheSameStaleClaim() throws Exception {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice);
        Instant now = Instant.parse("2026-06-01T00:10:00Z");
        Instant staleBefore = now.minus(Duration.ofMinutes(2));
        forceProcessing(memory.getId(), 1, now.minus(Duration.ofMinutes(5)));
        UUID memoryId = memory.getId().value().value();
        UUID userId = alice.value().value();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier start = new CyclicBarrier(2);
            AtomicInteger wins = new AtomicInteger();
            Runnable attempt = () -> {
                try {
                    start.await(10, TimeUnit.SECONDS);
                    if (queue.recoverStale(memory.getId(), staleBefore, 1, now, now.plusSeconds(30), "PROCESSING_TIMEOUT")) {
                        wins.incrementAndGet();
                    }
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            };
            Future<?> first = pool.submit(attempt);
            Future<?> second = pool.submit(attempt);
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
            assertThat(wins).hasValue(1);
            assertThat(indexingRow(memory.getId()).status()).isEqualTo(IndexingStatus.FAILED.name());
            assertThat(indexingRow(memory.getId()).errorCode()).isEqualTo("PROCESSING_TIMEOUT");
        } finally {
            pool.shutdownNow();
            jdbc.update("DELETE FROM preference_memories WHERE id = ?", memoryId);
            jdbc.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    private Runnable requeueOnce(PreferenceMemoryId id, Instant now, CyclicBarrier start, AtomicInteger wins) {
        return () -> {
            try {
                start.await(10, TimeUnit.SECONDS);
                if (queue.requeue(id, 3, now)) {
                    wins.incrementAndGet();
                }
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        };
    }

    private void forceFailure(PreferenceMemoryId id, int attempts, Instant retryAt) {
        jdbc.update("""
                UPDATE preference_memories
                   SET indexing_status = 'FAILED', indexing_attempts = ?, next_retry_at = ?,
                       processing_started_at = NULL
                 WHERE id = ?
                """, attempts, java.sql.Timestamp.from(retryAt), id.value().value());
    }

    private void forceProcessing(PreferenceMemoryId id, int attempts, Instant startedAt) {
        jdbc.update("""
                UPDATE preference_memories
                   SET indexing_status = 'PROCESSING', indexing_attempts = ?, processing_started_at = ?,
                       next_retry_at = NULL
                 WHERE id = ?
                """, attempts, java.sql.Timestamp.from(startedAt), id.value().value());
    }

    private Runnable claimOnce(PreferenceMemoryId id, CyclicBarrier start, AtomicInteger wins) {
        return () -> {
            try {
                start.await(10, TimeUnit.SECONDS);
                if (memories.claimForIndexing(id).isPresent()) {
                    wins.incrementAndGet();
                }
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        };
    }

    private PreferenceMemory confirmed(UserId userId) {
        return confirmed(userId, TEXT);
    }

    private PreferenceMemory confirmed(UserId userId, String text) {
        return memories.insertAll(java.util.List.of(PreferenceMemory.confirmedFromOnboarding(userId, text))).get(0);
    }

    private UserId persistedUser() {
        UserEntity saved = users.saveAndFlush(UserEntity.builder()
                .spotifyUserId("spotify-" + UUID.randomUUID())
                .accessToken("encrypted-access-placeholder")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .build());
        return new UserId(new DomainId(saved.getId()));
    }

    private IndexingRow indexingRow(PreferenceMemoryId id) {
        return jdbc.queryForObject("""
                SELECT indexing_status, indexing_attempts, next_retry_at, processing_started_at,
                       indexed_at, last_indexing_error_code
                  FROM preference_memories
                 WHERE id = ?
                """, (rs, row) -> new IndexingRow(
                rs.getString("indexing_status"),
                rs.getInt("indexing_attempts"),
                rs.getTimestamp("next_retry_at") == null ? null : rs.getTimestamp("next_retry_at").toInstant(),
                rs.getTimestamp("processing_started_at") == null ? null : rs.getTimestamp("processing_started_at").toInstant(),
                rs.getTimestamp("indexed_at") == null ? null : rs.getTimestamp("indexed_at").toInstant(),
                rs.getString("last_indexing_error_code")), id.value().value());
    }

    private record IndexingRow(
            String status,
            int attempts,
            Instant nextRetryAt,
            Instant processingStartedAt,
            Instant indexedAt,
            String errorCode) {
    }

    private static final class ScriptedEmbedding implements PreferenceEmbeddingPort {
        private final java.util.List<String> texts = new java.util.ArrayList<>();
        private RuntimeException failure;

        @Override
        public EmbeddingVector embed(String text) {
            texts.add(text);
            if (failure != null) {
                throw failure;
            }
            float[] values = new float[1536];
            values[0] = 0.25f;
            return EmbeddingVector.of(MODEL, values, 1536);
        }
    }
}
