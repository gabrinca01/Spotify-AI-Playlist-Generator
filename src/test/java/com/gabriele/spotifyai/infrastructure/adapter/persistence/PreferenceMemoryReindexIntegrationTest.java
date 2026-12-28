package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.shared.DomainId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.PreferencePersistenceMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Manual reindex against PostgreSQL. The conditional update is the concurrency control.
 */
@Import({PreferenceMemoryRepositoryAdapter.class, PreferencePersistenceMapper.class})
@TestPropertySource(properties = "app.preferences.indexing.reindex-tests=true")
@DisplayName("Preference memory manual reindex")
class PreferenceMemoryReindexIntegrationTest extends AbstractPersistenceIntegrationTest {

    @Autowired
    private PreferenceMemoryRepositoryAdapter memories;

    @Autowired
    private com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("shouldResetAnIndexedMemoryToPending")
    void shouldResetAnIndexedMemoryToPending() {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice, "I enjoy atmospheric music.");
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.markIndexed(memory.getId())).isTrue();

        assertThat(memories.requeueForManualIndexing(memory.getId(), alice)).isTrue();

        Row row = row(memory.getId());
        assertThat(row.status()).isEqualTo(IndexingStatus.PENDING.name());
        assertThat(row.confirmation()).isEqualTo(ConfirmationStatus.CONFIRMED.name());
        assertThat(row.attempts()).isZero();
        assertThat(row.processingStartedAt()).isNull();
        assertThat(row.errorCode()).isNull();
    }

    @Test
    @DisplayName("shouldClearRetryStateWhenAFailedMemoryIsRequeued")
    void shouldClearRetryStateWhenAFailedMemoryIsRequeued() {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice, "I enjoy atmospheric music.");
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.markIndexingFailed(memory.getId(), "PROVIDER_UNAVAILABLE",
                Instant.parse("2026-06-01T00:00:00Z"))).isTrue();

        assertThat(memories.requeueForManualIndexing(memory.getId(), alice)).isTrue();
        assertThat(memories.requeueForManualIndexing(memory.getId(), alice)).isFalse();

        Row row = row(memory.getId());
        assertThat(row.status()).isEqualTo(IndexingStatus.PENDING.name());
        assertThat(row.confirmation()).isEqualTo(ConfirmationStatus.CONFIRMED.name());
        assertThat(row.attempts()).isZero();
        assertThat(row.nextRetryAt()).isNull();
        assertThat(row.processingStartedAt()).isNull();
        assertThat(row.errorCode()).isNull();
    }

    @Test
    @DisplayName("shouldNotResetAClaimedMemoryOrAnotherUsersRow")
    void shouldNotResetAClaimedMemoryOrAnotherUsersRow() {
        UserId alice = persistedUser();
        UserId bob = persistedUser();
        PreferenceMemory processing = confirmed(alice, "I enjoy atmospheric music.");
        PreferenceMemory indexed = confirmed(alice, "I prefer energetic music.");
        assertThat(memories.claimForIndexing(processing.getId())).isPresent();
        assertThat(memories.claimForIndexing(indexed.getId())).isPresent();
        assertThat(memories.markIndexed(indexed.getId())).isTrue();

        assertThat(memories.requeueForManualIndexing(processing.getId(), alice)).isFalse();
        assertThat(memories.requeueForManualIndexing(indexed.getId(), bob)).isFalse();

        assertThat(row(processing.getId()).status()).isEqualTo(IndexingStatus.PROCESSING.name());
        assertThat(row(processing.getId()).confirmation()).isEqualTo(ConfirmationStatus.CONFIRMED.name());
        assertThat(row(indexed.getId()).status()).isEqualTo(IndexingStatus.INDEXED.name());
        assertThat(row(indexed.getId()).userId()).isEqualTo(alice.value().value());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("shouldKeepOnePendingRowWhenTwoReindexRequestsRace")
    void shouldKeepOnePendingRowWhenTwoReindexRequestsRace() throws Exception {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice, "I enjoy atmospheric music.");
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.markIndexed(memory.getId())).isTrue();
        UUID memoryId = memory.getId().value().value();
        UUID userId = alice.value().value();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier start = new CyclicBarrier(2);
            AtomicInteger wins = new AtomicInteger();
            Future<?> first = pool.submit(reindex(memory.getId(), alice, start, wins));
            Future<?> second = pool.submit(reindex(memory.getId(), alice, start, wins));
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
            assertThat(wins).hasValue(1);
            Row row = row(memory.getId());
            assertThat(row.status()).isEqualTo(IndexingStatus.PENDING.name());
            assertThat(row.confirmation()).isEqualTo(ConfirmationStatus.CONFIRMED.name());
            assertThat(row.attempts()).isZero();
        } finally {
            pool.shutdownNow();
            jdbc.update("DELETE FROM preference_memories WHERE id = ?", memoryId);
            jdbc.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    private Runnable reindex(PreferenceMemoryId id, UserId owner, CyclicBarrier start, AtomicInteger wins) {
        return () -> {
            try {
                start.await(10, TimeUnit.SECONDS);
                if (memories.requeueForManualIndexing(id, owner)) {
                    wins.incrementAndGet();
                }
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        };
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

    private Row row(PreferenceMemoryId id) {
        return jdbc.queryForObject("""
                SELECT user_id, confirmation_status, indexing_status, indexing_attempts,
                       next_retry_at, processing_started_at, last_indexing_error_code
                  FROM preference_memories
                 WHERE id = ?
                """, (rs, ignored) -> new Row(
                rs.getObject("user_id", UUID.class),
                rs.getString("confirmation_status"),
                rs.getString("indexing_status"),
                rs.getInt("indexing_attempts"),
                rs.getTimestamp("next_retry_at") == null ? null : rs.getTimestamp("next_retry_at").toInstant(),
                rs.getTimestamp("processing_started_at") == null ? null : rs.getTimestamp("processing_started_at").toInstant(),
                rs.getString("last_indexing_error_code")), id.value().value());
    }

    private record Row(
            UUID userId,
            String confirmation,
            String status,
            int attempts,
            Instant nextRetryAt,
            Instant processingStartedAt,
            String errorCode) {
    }
}
