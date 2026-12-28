package com.gabriele.spotifyai.infrastructure.evaluation;

import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import com.gabriele.spotifyai.domain.shared.DomainId;
import com.gabriele.spotifyai.domain.user.UserId;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JDBC memory store for one evaluation run. It is not the production repository.
 * The evaluation deletes only the user it created.
 */
final class JdbcEvalPreferenceMemoryRepository implements PreferenceMemoryRepositoryPort {

    private final JdbcTemplate jdbc;

    JdbcEvalPreferenceMemoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<PreferenceMemory> insertAll(List<PreferenceMemory> memories) {
        for (PreferenceMemory memory : memories) {
            jdbc.update("""
                    INSERT INTO preference_memories (
                        id, user_id, content, origin, confirmation_status, indexing_status,
                        indexing_attempts, created_at, updated_at, confirmed_at)
                    VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, ?)
                    """,
                    memory.getId().value().value(),
                    memory.getUserId().value().value(),
                    memory.getContent(),
                    memory.getOrigin().name(),
                    memory.getConfirmationStatus().name(),
                    memory.getIndexingStatus().name(),
                    Timestamp.from(memory.getCreatedAt()),
                    Timestamp.from(memory.getUpdatedAt()),
                    memory.getConfirmedAt() == null ? null : Timestamp.from(memory.getConfirmedAt()));
        }
        return List.copyOf(memories);
    }

    @Override
    public Optional<PreferenceMemory> findById(PreferenceMemoryId id) {
        List<PreferenceMemory> rows = jdbc.query("""
                SELECT id, user_id, content, origin, confirmation_status, indexing_status,
                       created_at, updated_at, confirmed_at
                  FROM preference_memories
                 WHERE id = ?
                """, (rs, row) -> PreferenceMemory.restore(
                PreferenceMemoryId.of(rs.getObject("id", UUID.class).toString()),
                new UserId(new DomainId(rs.getObject("user_id", UUID.class))),
                rs.getString("content"),
                PreferenceOrigin.valueOf(rs.getString("origin")),
                ConfirmationStatus.valueOf(rs.getString("confirmation_status")),
                IndexingStatus.valueOf(rs.getString("indexing_status")),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getTimestamp("confirmed_at") == null ? null : rs.getTimestamp("confirmed_at").toInstant()),
                id.value().value());
        return rows.stream().findFirst();
    }

    @Override
    public Optional<PreferenceMemory> claimForIndexing(PreferenceMemoryId id) {
        int updated = jdbc.update("""
                UPDATE preference_memories
                   SET indexing_status = 'PROCESSING',
                       indexing_attempts = indexing_attempts + 1,
                       processing_started_at = ?,
                       updated_at = ?,
                       last_indexing_error_code = NULL
                 WHERE id = ?
                   AND confirmation_status = 'CONFIRMED'
                   AND indexing_status = 'PENDING'
                """, Timestamp.from(Instant.now()), Timestamp.from(Instant.now()), id.value().value());
        if (updated != 1) {
            return Optional.empty();
        }
        return findById(id);
    }

    @Override
    public boolean markIndexed(PreferenceMemoryId id) {
        return jdbc.update("""
                UPDATE preference_memories
                   SET indexing_status = 'INDEXED',
                       indexed_at = ?,
                       updated_at = ?,
                       processing_started_at = NULL,
                       last_indexing_error_code = NULL
                 WHERE id = ?
                   AND indexing_status = 'PROCESSING'
                """, Timestamp.from(Instant.now()), Timestamp.from(Instant.now()), id.value().value()) == 1;
    }

    @Override
    public boolean markIndexingFailed(PreferenceMemoryId id, String errorCode, Instant nextRetryAt) {
        return jdbc.update("""
                UPDATE preference_memories
                   SET indexing_status = 'FAILED',
                       updated_at = ?,
                       processing_started_at = NULL,
                       last_indexing_error_code = ?,
                       next_retry_at = ?
                 WHERE id = ?
                   AND indexing_status = 'PROCESSING'
                """, Timestamp.from(Instant.now()), errorCode,
                nextRetryAt == null ? null : Timestamp.from(nextRetryAt), id.value().value()) == 1;
    }

    @Override
    public int indexingAttempts(PreferenceMemoryId id) {
        Integer attempts = jdbc.queryForObject(
                "SELECT indexing_attempts FROM preference_memories WHERE id = ?",
                Integer.class, id.value().value());
        return attempts == null ? 0 : attempts;
    }

    @Override
    public int deleteAllByUserId(UserId userId) {
        return jdbc.update("DELETE FROM preference_memories WHERE user_id = ?", userId.value().value());
    }

    @Override
    public List<PreferenceMemory> findByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
        throw new UnsupportedOperationException("Evaluation repository does not list memories");
    }

    @Override
    public long countByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
        Long count = jdbc.queryForObject("""
                SELECT count(*)
                  FROM preference_memories
                 WHERE user_id = ?
                   AND confirmation_status = ?
                """, Long.class, userId.value().value(), status.name());
        return count == null ? 0L : count;
    }

    /**
     * Confirmed INDEXED memories of this user whose stored vector matches the model
     * and dimension. Evaluation-only: this is not a production port.
     */
    long countIndexedEmbeddings(UserId userId, String model, int dimensions) {
        Long count = jdbc.queryForObject("""
                SELECT count(*)
                  FROM preference_memories m
                  JOIN preference_memory_embeddings e
                    ON e.memory_id = m.id
                   AND e.user_id = m.user_id
                 WHERE m.user_id = ?
                   AND m.confirmation_status = 'CONFIRMED'
                   AND m.indexing_status = 'INDEXED'
                   AND e.embedding_model = ?
                   AND e.dimensions = ?
                   AND e.embedding IS NOT NULL
                   AND vector_dims(e.embedding) = ?
                """, Long.class, userId.value().value(), model, dimensions, dimensions);
        return count == null ? 0L : count;
    }

    @Override
    public Optional<PreferenceMemory> findByIdAndUserId(PreferenceMemoryId id, UserId userId) {
        throw new UnsupportedOperationException("Evaluation repository does not look up by owner");
    }

    @Override
    public boolean updateFromPending(PreferenceMemory memory) {
        throw new UnsupportedOperationException("Evaluation repository does not confirm suggestions");
    }

    @Override
    public boolean requeueForManualIndexing(PreferenceMemoryId id, UserId userId) {
        throw new UnsupportedOperationException("Evaluation repository does not reindex");
    }
}
