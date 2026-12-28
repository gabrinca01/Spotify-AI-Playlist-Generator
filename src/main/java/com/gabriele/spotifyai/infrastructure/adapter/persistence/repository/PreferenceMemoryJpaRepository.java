package com.gabriele.spotifyai.infrastructure.adapter.persistence.repository;

import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.PreferenceMemoryEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data repository for {@link PreferenceMemoryEntity}. Every query is scoped by
 * {@code userId}.
 */
public interface PreferenceMemoryJpaRepository extends JpaRepository<PreferenceMemoryEntity, UUID> {

    List<PreferenceMemoryEntity> findByUserIdAndConfirmationStatusOrderByCreatedAtAsc(
            UUID userId, String confirmationStatus);

    long countByUserIdAndConfirmationStatus(UUID userId, String confirmationStatus);

    Optional<PreferenceMemoryEntity> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Status transition guarded by the current row still being PENDING and owned by
     * {@code userId}. Returns the number of rows updated, which is 0 or 1.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PreferenceMemoryEntity m
               SET m.confirmationStatus = :status,
                   m.indexingStatus = :indexingStatus,
                   m.updatedAt = :updatedAt,
                   m.confirmedAt = :confirmedAt
             WHERE m.id = :id
               AND m.userId = :userId
               AND m.confirmationStatus = 'PENDING'
            """)
    int updateFromPending(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("status") String status,
            @Param("indexingStatus") String indexingStatus,
            @Param("updatedAt") Instant updatedAt,
            @Param("confirmedAt") Instant confirmedAt);

    /**
     * One row moves from PENDING to PROCESSING. A concurrent claim updates nothing.
     *
     * @return number of rows updated, 0 or 1
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PreferenceMemoryEntity m
               SET m.indexingStatus = 'PROCESSING',
                   m.indexingAttempts = m.indexingAttempts + 1,
                   m.processingStartedAt = :now,
                   m.updatedAt = :now,
                   m.lastIndexingErrorCode = null
             WHERE m.id = :id
               AND m.confirmationStatus = 'CONFIRMED'
               AND m.indexingStatus = 'PENDING'
            """)
    int claimForIndexing(@Param("id") UUID id, @Param("now") Instant now);

    /**
     * Completes a claim this process already holds.
     *
     * @return number of rows updated, 0 or 1
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PreferenceMemoryEntity m
               SET m.indexingStatus = 'INDEXED',
                   m.indexedAt = :now,
                   m.updatedAt = :now,
                   m.processingStartedAt = null,
                   m.lastIndexingErrorCode = null
             WHERE m.id = :id
               AND m.indexingStatus = 'PROCESSING'
            """)
    int markIndexed(@Param("id") UUID id, @Param("now") Instant now);

    /**
     * Records a failed claim without scheduling a retry.
     *
     * @return number of rows updated, 0 or 1
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PreferenceMemoryEntity m
               SET m.indexingStatus = 'FAILED',
                   m.updatedAt = :now,
                   m.processingStartedAt = null,
                   m.lastIndexingErrorCode = :errorCode,
                   m.nextRetryAt = :nextRetryAt
             WHERE m.id = :id
               AND m.indexingStatus = 'PROCESSING'
            """)
    int markIndexingFailed(
            @Param("id") UUID id,
            @Param("errorCode") String errorCode,
            @Param("nextRetryAt") Instant nextRetryAt,
            @Param("now") Instant now);

    @Query("SELECT m.indexingAttempts FROM PreferenceMemoryEntity m WHERE m.id = :id")
    Integer findIndexingAttempts(@Param("id") UUID id);

    /**
     * Manual reindex. Matches only a confirmed indexed or failed row owned by
     * {@code userId}, so a processing claim or another user's row is not reset.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PreferenceMemoryEntity m
               SET m.indexingStatus = 'PENDING',
                   m.indexingAttempts = 0,
                   m.nextRetryAt = null,
                   m.processingStartedAt = null,
                   m.lastIndexingErrorCode = null,
                   m.updatedAt = :now
             WHERE m.id = :id
               AND m.userId = :userId
               AND m.confirmationStatus = 'CONFIRMED'
               AND m.indexingStatus IN ('INDEXED', 'FAILED')
            """)
    int requeueForManualIndexing(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("now") Instant now);

    /**
     * Bulk delete in one statement. Rows in tables that reference preference_memories with
     * ON DELETE CASCADE are removed by the database in the same statement.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM PreferenceMemoryEntity m WHERE m.userId = :userId")
    int deleteAllByUserId(@Param("userId") UUID userId);

    @Query("""
            SELECT m.id FROM PreferenceMemoryEntity m
             WHERE m.confirmationStatus = 'CONFIRMED'
               AND m.indexingStatus = 'PENDING'
             ORDER BY m.createdAt ASC, m.id ASC
            """)
    List<UUID> findPendingIndexingIds(Pageable pageable);

    @Query("""
            SELECT m.id FROM PreferenceMemoryEntity m
             WHERE m.confirmationStatus = 'CONFIRMED'
               AND m.indexingStatus = 'FAILED'
               AND m.nextRetryAt IS NOT NULL
               AND m.nextRetryAt <= :now
               AND m.indexingAttempts < :maxAttempts
             ORDER BY m.nextRetryAt ASC, m.createdAt ASC
            """)
    List<UUID> findDueRetryIds(@Param("now") Instant now, @Param("maxAttempts") int maxAttempts, Pageable pageable);

    @Query("""
            SELECT m.id, m.indexingAttempts FROM PreferenceMemoryEntity m
             WHERE m.confirmationStatus = 'CONFIRMED'
               AND m.indexingStatus = 'PROCESSING'
               AND m.processingStartedAt < :staleBefore
             ORDER BY m.processingStartedAt ASC, m.id ASC
            """)
    List<Object[]> findStaleProcessing(@Param("staleBefore") Instant staleBefore, Pageable pageable);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PreferenceMemoryEntity m
               SET m.indexingStatus = 'PENDING',
                   m.nextRetryAt = null,
                   m.updatedAt = :now
             WHERE m.id = :id
               AND m.confirmationStatus = 'CONFIRMED'
               AND m.indexingStatus = 'FAILED'
               AND m.nextRetryAt IS NOT NULL
               AND m.nextRetryAt <= :now
               AND m.indexingAttempts < :maxAttempts
            """)
    int requeueForRetry(@Param("id") UUID id, @Param("maxAttempts") int maxAttempts, @Param("now") Instant now);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE PreferenceMemoryEntity m
               SET m.indexingStatus = 'FAILED',
                   m.lastIndexingErrorCode = :errorCode,
                   m.processingStartedAt = null,
                   m.updatedAt = :now,
                   m.nextRetryAt = :nextRetryAt
             WHERE m.id = :id
               AND m.confirmationStatus = 'CONFIRMED'
               AND m.indexingStatus = 'PROCESSING'
               AND m.processingStartedAt < :staleBefore
               AND m.indexingAttempts = :attempts
            """)
    int recoverStaleProcessing(
            @Param("id") UUID id,
            @Param("staleBefore") Instant staleBefore,
            @Param("attempts") int attempts,
            @Param("now") Instant now,
            @Param("nextRetryAt") Instant nextRetryAt,
            @Param("errorCode") String errorCode);
}
