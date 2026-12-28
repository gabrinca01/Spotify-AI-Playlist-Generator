package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.EnergyLevel;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import com.gabriele.spotifyai.domain.preference.StructuredPreferences;
import com.gabriele.spotifyai.domain.preference.UserPreferenceProfile;
import com.gabriele.spotifyai.domain.shared.DomainId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.PreferencePersistenceMapper;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.PreferenceMemoryJpaRepository;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserPreferenceProfileJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Verifies the V3/V4 migrations and preference adapters against real PostgreSQL:
 * JSONB mapping, the atomic upsert, per-user scoping and cascade deletes.
 */
@Import({
        UserPreferenceProfileRepositoryAdapter.class,
        PreferenceMemoryRepositoryAdapter.class,
        PreferencePersistenceMapper.class
})
@DisplayName("Preference Persistence Integration")
class PreferencePersistenceIntegrationTest extends AbstractPersistenceIntegrationTest {

    @Autowired
    private UserPreferenceProfileRepositoryAdapter profileAdapter;

    @Autowired
    private PreferenceMemoryRepositoryAdapter memoryAdapter;

    @Autowired
    private UserPreferenceProfileJpaRepository profileJpaRepository;

    @Autowired
    private PreferenceMemoryJpaRepository memoryJpaRepository;

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("shouldRoundTripStructuredPreferencesIncludingNulls")
    void shouldRoundTripStructuredPreferencesIncludingNulls() {
        UserId alice = persistedUser();

        profileAdapter.upsert(UserPreferenceProfile.of(alice, new StructuredPreferences(
                List.of("indie rock"), List.of(1990, 2000), List.of("atmospheric"), EnergyLevel.HIGH, null, null)));

        var stored = profileAdapter.findByUserId(alice).orElseThrow().preferences();
        assertThat(stored.preferredGenres()).containsExactly("indie rock");
        assertThat(stored.preferredDecades()).containsExactly(1990, 2000);
        assertThat(stored.preferredMoods()).containsExactly("atmospheric");
        assertThat(stored.energy()).isEqualTo(EnergyLevel.HIGH);
        assertThat(stored.instrumental()).isNull();
        assertThat(stored.explicitContent()).isNull();
    }

    @Test
    @DisplayName("shouldKeepOneProfilePerUserAcrossRepeatedUpserts")
    void shouldKeepOneProfilePerUserAcrossRepeatedUpserts() {
        UserId alice = persistedUser();

        var first = profileAdapter.upsert(UserPreferenceProfile.of(alice, genres("jazz")));
        var second = profileAdapter.upsert(UserPreferenceProfile.of(alice, genres("blues")));

        assertThat(profileJpaRepository.count()).isEqualTo(1);
        assertThat(second.preferences().preferredGenres()).containsExactly("blues");
        assertThat(second.createdAt()).isEqualTo(first.createdAt());
    }

    @Test
    @DisplayName("shouldScopeMemoryQueriesAndDeletesToOwner")
    void shouldScopeMemoryQueriesAndDeletesToOwner() {
        UserId alice = persistedUser();
        UserId bob = persistedUser();
        memoryAdapter.insertAll(List.of(
                PreferenceMemory.confirmedFromOnboarding(alice, "Alice confirmed."),
                PreferenceMemory.suggestedFromFeedback(alice, "Alice pending.")));
        memoryAdapter.insertAll(List.of(PreferenceMemory.confirmedFromOnboarding(bob, "Bob confirmed.")));

        assertThat(memoryAdapter.findByUserIdAndStatus(alice, ConfirmationStatus.CONFIRMED))
                .extracting(PreferenceMemory::getContent).containsExactly("Alice confirmed.");
        assertThat(memoryAdapter.countByUserIdAndStatus(alice, ConfirmationStatus.PENDING)).isEqualTo(1);

        assertThat(memoryAdapter.deleteAllByUserId(alice)).isEqualTo(2);

        assertThat(memoryAdapter.findByUserIdAndStatus(alice, ConfirmationStatus.CONFIRMED)).isEmpty();
        assertThat(memoryAdapter.findByUserIdAndStatus(bob, ConfirmationStatus.CONFIRMED)).hasSize(1);
    }

    @Test
    @DisplayName("shouldDeleteProfileOnlyForOwner")
    void shouldDeleteProfileOnlyForOwner() {
        UserId alice = persistedUser();
        UserId bob = persistedUser();
        profileAdapter.upsert(UserPreferenceProfile.of(alice, genres("jazz")));
        profileAdapter.upsert(UserPreferenceProfile.of(bob, genres("rock")));

        profileAdapter.deleteByUserId(alice);

        assertThat(profileAdapter.findByUserId(alice)).isEmpty();
        assertThat(profileAdapter.findByUserId(bob)).isPresent();
    }

    @Test
    @DisplayName("shouldCascadePreferenceDeletionWhenUserIsDeleted")
    void shouldCascadePreferenceDeletionWhenUserIsDeleted() {
        UserId alice = persistedUser();
        profileAdapter.upsert(UserPreferenceProfile.of(alice, genres("jazz")));
        memoryAdapter.insertAll(List.of(PreferenceMemory.confirmedFromOnboarding(alice, "Alice text.")));
        memoryJpaRepository.flush();

        jdbcTemplate.update("DELETE FROM users WHERE id = ?", alice.value().value());

        assertThat(profileJpaRepository.count()).isZero();
        assertThat(memoryJpaRepository.count()).isZero();
    }

    @Test
    @DisplayName("shouldPersistPendingConfirmAndRejectForTheOwnerOnly")
    void shouldPersistPendingConfirmAndRejectForTheOwnerOnly() {
        UserId alice = persistedUser();
        UserId bob = persistedUser();
        PreferenceMemory pending = PreferenceMemory.suggestedFromFeedback(alice, "Remember this.");
        PreferenceMemory other = PreferenceMemory.suggestedFromFeedback(bob, "Bob's suggestion.");
        memoryAdapter.insertAll(List.of(pending, other));

        PreferenceMemory confirmed = pending.confirm();
        assertThat(memoryAdapter.updateFromPending(confirmed)).isTrue();
        assertThat(memoryAdapter.updateFromPending(confirmed)).isFalse();

        PreferenceMemory stored = memoryAdapter.findByIdAndUserId(pending.getId(), alice).orElseThrow();
        assertThat(stored.getConfirmationStatus()).isEqualTo(ConfirmationStatus.CONFIRMED);
        assertThat(stored.getIndexingStatus()).isEqualTo(IndexingStatus.PENDING);
        assertThat(stored.getConfirmedAt()).isCloseTo(confirmed.getConfirmedAt(), within(1, ChronoUnit.MICROS));
        assertThat(stored.getUpdatedAt()).isCloseTo(confirmed.getUpdatedAt(), within(1, ChronoUnit.MICROS));

        PreferenceMemory rejected = other.reject();
        assertThat(memoryAdapter.updateFromPending(rejected)).isTrue();
        PreferenceMemory storedRejection = memoryAdapter.findByIdAndUserId(other.getId(), bob).orElseThrow();
        assertThat(storedRejection.getConfirmationStatus()).isEqualTo(ConfirmationStatus.REJECTED);
        assertThat(storedRejection.getIndexingStatus()).isEqualTo(IndexingStatus.NOT_APPLICABLE);
        assertThat(storedRejection.getConfirmedAt()).isNull();
        assertThat(storedRejection.getUpdatedAt()).isCloseTo(rejected.getUpdatedAt(), within(1, ChronoUnit.MICROS));

        assertThat(memoryAdapter.findByIdAndUserId(pending.getId(), bob)).isEmpty();
        PreferenceMemory forged = PreferenceMemory.restore(
                pending.getId(), bob, pending.getContent(), PreferenceOrigin.EXPLICIT_FEEDBACK,
                ConfirmationStatus.REJECTED, IndexingStatus.NOT_APPLICABLE,
                pending.getCreatedAt(), Instant.now(), null);
        assertThat(memoryAdapter.updateFromPending(forged)).isFalse();
        assertThat(memoryAdapter.findByIdAndUserId(pending.getId(), alice).orElseThrow().getConfirmationStatus())
                .isEqualTo(ConfirmationStatus.CONFIRMED);
    }

    @Test
    @DisplayName("shouldRejectConfirmedMemoryWithoutConfirmationTimeAtDatabaseLevel")
    void shouldRejectConfirmedMemoryWithoutConfirmationTimeAtDatabaseLevel() {
        UserId alice = persistedUser();

        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO preference_memories (id, user_id, content, origin, confirmation_status)
                VALUES (?, ?, 'text', 'ONBOARDING', 'CONFIRMED')
                """, UUID.randomUUID(), alice.value().value()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("shouldRejectASecondLiveCopyOfTheSameText")
    void shouldRejectASecondLiveCopyOfTheSameText() {
        UserId alice = persistedUser();
        memoryAdapter.insertAll(List.of(PreferenceMemory.confirmedFromOnboarding(alice, "Same Text")));

        assertThatThrownBy(() -> memoryAdapter.insertAll(List.of(
                PreferenceMemory.confirmedFromOnboarding(alice, "same text"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("shouldStoreOneVectorPerMemoryAndRejectDuplicateLiveText")
    void shouldStoreOneVectorPerMemoryAndRejectDuplicateLiveText() throws Exception {
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_extension WHERE extname = 'vector'", Integer.class)).isEqualTo(1);

        UserId alice = persistedUser();
        UserId bob = persistedUser();
        PreferenceMemory original = PreferenceMemory.confirmedFromOnboarding(alice, "Same Text");
        memoryAdapter.insertAll(List.of(original));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT indexing_status FROM preference_memories WHERE id = ?",
                String.class, original.getId().value().value())).isEqualTo("PENDING");

        PreferenceMemory bobs = PreferenceMemory.confirmedFromOnboarding(bob, "same text");
        memoryAdapter.insertAll(List.of(bobs));
        memoryAdapter.insertAll(List.of(PreferenceMemory.suggestedFromFeedback(alice, "same text").reject()));

        jdbcTemplate.update("""
                INSERT INTO preference_memory_embeddings
                    (memory_id, user_id, embedding_model, dimensions, embedding, content_hash, indexed_at)
                VALUES (?, ?, 'text-embedding-3-small', 1536, ?, ?, now())
                """, original.getId().value().value(), alice.value().value(),
                vectorLiteral(1536), "a".repeat(64));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT vector_dims(embedding) FROM preference_memory_embeddings WHERE memory_id = ?",
                Integer.class, original.getId().value().value())).isEqualTo(1536);
        jdbcTemplate.update("""
                INSERT INTO preference_memory_embeddings
                    (memory_id, user_id, embedding_model, dimensions, embedding, content_hash, indexed_at)
                VALUES (?, ?, 'bge-m3', 1024, ?, ?, now())
                """, bobs.getId().value().value(), bob.value().value(),
                vectorLiteral(1024), "b".repeat(64));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT vector_dims(embedding) FROM preference_memory_embeddings WHERE memory_id = ?",
                Integer.class, bobs.getId().value().value())).isEqualTo(1024);
        jdbcTemplate.update("DELETE FROM preference_memories WHERE id = ?", original.getId().value().value());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM preference_memory_embeddings WHERE memory_id = ?",
                Integer.class, original.getId().value().value())).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT vector_dims(embedding) FROM preference_memory_embeddings WHERE memory_id = ?",
                Integer.class, bobs.getId().value().value())).isEqualTo(1024);
        PreferenceMemory mismatched = PreferenceMemory.confirmedFromOnboarding(alice, "A different sentence");
        memoryAdapter.insertAll(List.of(mismatched));
        jdbcTemplate.execute("SAVEPOINT mismatched_dimensions");
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO preference_memory_embeddings
                    (memory_id, user_id, embedding_model, dimensions, embedding, content_hash, indexed_at)
                VALUES (?, ?, 'text-embedding-3-small', 1536, ?, ?, now())
                """, mismatched.getId().value().value(), alice.value().value(),
                vectorLiteral(3), "c".repeat(64)))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbcTemplate.execute("ROLLBACK TO SAVEPOINT mismatched_dimensions");
    }

    private static org.postgresql.util.PGobject vectorLiteral(int dimensions) throws java.sql.SQLException {
        var value = new org.postgresql.util.PGobject();
        value.setType("vector");
        value.setValue("[" + String.join(",", java.util.Collections.nCopies(dimensions, "0")) + "]");
        return value;
    }

    private UserId persistedUser() {
        UserEntity saved = userJpaRepository.saveAndFlush(UserEntity.builder()
                .spotifyUserId("spotify-" + UUID.randomUUID())
                .accessToken("encrypted-access-placeholder")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .build());
        return new UserId(new DomainId(saved.getId()));
    }

    private static StructuredPreferences genres(String genre) {
        return new StructuredPreferences(List.of(genre), null, null, null, null, null);
    }
}
