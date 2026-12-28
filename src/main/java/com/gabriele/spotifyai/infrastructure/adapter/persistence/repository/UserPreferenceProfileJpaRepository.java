package com.gabriele.spotifyai.infrastructure.adapter.persistence.repository;

import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserPreferenceProfileEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Spring Data repository for {@link UserPreferenceProfileEntity}.
 */
public interface UserPreferenceProfileJpaRepository extends JpaRepository<UserPreferenceProfileEntity, UUID> {

    /**
     * Inserts or replaces the profile in a single statement. The primary key on
     * {@code user_id} is the conflict target, so concurrent first saves cannot create two
     * profiles and the losing request updates instead of failing. {@code created_at} is
     * left unchanged on update.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO user_preference_profiles (
                user_id, preferred_genres, preferred_decades, preferred_moods,
                energy, instrumental, explicit_content, created_at, updated_at)
            VALUES (
                :userId, CAST(:genres AS jsonb), CAST(:decades AS jsonb), CAST(:moods AS jsonb),
                CAST(:energy AS varchar), CAST(:instrumental AS varchar), CAST(:explicitContent AS varchar),
                :now, :now)
            ON CONFLICT (user_id) DO UPDATE SET
                preferred_genres  = EXCLUDED.preferred_genres,
                preferred_decades = EXCLUDED.preferred_decades,
                preferred_moods   = EXCLUDED.preferred_moods,
                energy            = EXCLUDED.energy,
                instrumental      = EXCLUDED.instrumental,
                explicit_content  = EXCLUDED.explicit_content,
                updated_at        = EXCLUDED.updated_at
            """, nativeQuery = true)
    int upsert(
            @Param("userId") UUID userId,
            @Param("genres") String genresJson,
            @Param("decades") String decadesJson,
            @Param("moods") String moodsJson,
            @Param("energy") String energy,
            @Param("instrumental") String instrumental,
            @Param("explicitContent") String explicitContent,
            @Param("now") Instant now);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM UserPreferenceProfileEntity p WHERE p.userId = :userId")
    int deleteByUserId(@Param("userId") UUID userId);
}
