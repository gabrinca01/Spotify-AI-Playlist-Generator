package com.gabriele.spotifyai.infrastructure.adapter.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * JPA entity for the user_preference_profiles table. Writes go through the atomic upsert in
 * {@code UserPreferenceProfileJpaRepository}; this entity is used for reads.
 */
@Entity
@Table(name = "user_preference_profiles")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserPreferenceProfileEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "preferred_genres", columnDefinition = "jsonb", nullable = false)
    private List<String> preferredGenres;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "preferred_decades", columnDefinition = "jsonb", nullable = false)
    private List<Integer> preferredDecades;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "preferred_moods", columnDefinition = "jsonb", nullable = false)
    private List<String> preferredMoods;

    @Column(name = "energy")
    private String energy;

    @Column(name = "instrumental")
    private String instrumental;

    @Column(name = "explicit_content")
    private String explicitContent;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
