package com.gabriele.spotifyai.infrastructure.adapter.persistence.repository;

import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.PreferenceMemoryEntity;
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
     * Bulk delete in one statement. Rows in tables that reference preference_memories with
     * ON DELETE CASCADE are removed by the database in the same statement.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM PreferenceMemoryEntity m WHERE m.userId = :userId")
    int deleteAllByUserId(@Param("userId") UUID userId);
}
