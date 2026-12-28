package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.shared.DomainId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserEntity;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper.PreferencePersistenceMapper;
import com.gabriele.spotifyai.shared.exception.PreferenceEmbeddingException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PGobject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Vector persistence against the pgvector Testcontainers database. No provider is called.
 */
@Import({
        PgVectorPreferenceMemoryIndexAdapter.class,
        PreferenceMemoryRepositoryAdapter.class,
        PreferencePersistenceMapper.class
})
@DisplayName("Preference memory index")
class PreferenceMemoryIndexIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final String MODEL = "text-embedding-3-small";
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);

    @Autowired
    private PgVectorPreferenceMemoryIndexAdapter index;

    @Autowired
    private PreferenceMemoryRepositoryAdapter memories;

    @Autowired
    private com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("shouldInsertOneVectorForAConfirmedMemory")
    void shouldInsertOneVectorForAConfirmedMemory() {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice, "I enjoy atmospheric music.");

        index.upsert(memory.getId(), alice, vector(0.25f), HASH_A);

        assertThat(countFor(memory)).isEqualTo(1);
        StoredEmbedding stored = stored(memory);
        assertThat(stored.memoryId()).isEqualTo(memory.getId().value().value());
        assertThat(stored.userId()).isEqualTo(alice.value().value());
        assertThat(stored.model()).isEqualTo(MODEL);
        assertThat(stored.dimensions()).isEqualTo(1536);
        assertThat(stored.vectorDimensions()).isEqualTo(1536);
        assertThat(stored.firstValue()).isEqualTo(0.25f);
        assertThat(stored.contentHash()).isEqualTo(HASH_A);
        assertThat(stored.indexedAt()).isNotNull();
    }

    @Test
    @DisplayName("shouldReplaceTheVectorOnASecondUpsert")
    void shouldReplaceTheVectorOnASecondUpsert() {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice, "I enjoy atmospheric music.");
        index.upsert(memory.getId(), alice, vector(0.25f), HASH_A);

        index.upsert(memory.getId(), alice, vector(0.75f), HASH_B);

        assertThat(countFor(memory)).isEqualTo(1);
        StoredEmbedding stored = stored(memory);
        assertThat(stored.firstValue()).isEqualTo(0.75f);
        assertThat(stored.contentHash()).isEqualTo(HASH_B);
        assertThat(stored.model()).isEqualTo(MODEL);
        assertThat(stored.dimensions()).isEqualTo(1536);
    }

    @Test
    @DisplayName("shouldRejectAnEmbeddingForAnotherUsersMemory")
    void shouldRejectAnEmbeddingForAnotherUsersMemory() {
        UserId alice = persistedUser();
        UserId bob = persistedUser();
        PreferenceMemory alices = confirmed(alice, "Alice likes jazz.");
        confirmed(bob, "Bob likes ambient music.");

        jdbc.execute("SAVEPOINT mismatched_owner");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO preference_memory_embeddings
                    (memory_id, user_id, embedding_model, dimensions, embedding, content_hash, indexed_at)
                VALUES (?, ?, ?, 1536, ?, ?, now())
                """, alices.getId().value().value(), bob.value().value(), MODEL, vectorParameter(vector(0.1f)), HASH_A))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.execute("ROLLBACK TO SAVEPOINT mismatched_owner");

        assertThat(countFor(alices)).isZero();
    }

    @Test
    @DisplayName("shouldRefuseToOverwriteAVectorWithAnotherUsersId")
    void shouldRefuseToOverwriteAVectorWithAnotherUsersId() {
        UserId alice = persistedUser();
        UserId bob = persistedUser();
        PreferenceMemory alices = confirmed(alice, "Alice likes jazz.");
        index.upsert(alices.getId(), alice, vector(0.25f), HASH_A);

        assertThatThrownBy(() -> index.upsert(alices.getId(), bob, vector(0.9f), HASH_B))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("owner");

        StoredEmbedding stored = stored(alices);
        assertThat(stored.userId()).isEqualTo(alice.value().value());
        assertThat(stored.firstValue()).isEqualTo(0.25f);
        assertThat(stored.contentHash()).isEqualTo(HASH_A);
        assertThat(countFor(alices)).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldDeleteTheVectorWhenTheMemoryIsDeleted")
    void shouldDeleteTheVectorWhenTheMemoryIsDeleted() {
        UserId alice = persistedUser();
        PreferenceMemory memory = confirmed(alice, "I enjoy atmospheric music.");
        index.upsert(memory.getId(), alice, vector(0.25f), HASH_A);

        jdbc.update("DELETE FROM preference_memories WHERE id = ?", memory.getId().value().value());

        assertThat(countFor(memory)).isZero();
    }

    @Test
    @DisplayName("shouldPersist1024And1536WithoutDroppingEither")
    void shouldPersist1024And1536WithoutDroppingEither() {
        UserId alice = persistedUser();
        PreferenceMemory openAi = confirmed(alice, "I enjoy atmospheric music.");
        PreferenceMemory local = confirmed(alice, "I prefer quiet music while reading.");
        index.upsert(openAi.getId(), alice, vector(0.25f), HASH_A);
        float[] localValues = new float[1024];
        localValues[0] = 0.5f;
        index.upsert(local.getId(), alice, EmbeddingVector.of("bge-m3", localValues, 1024), HASH_B);

        assertThat(stored(openAi).dimensions()).isEqualTo(1536);
        assertThat(stored(openAi).vectorDimensions()).isEqualTo(1536);
        assertThat(stored(openAi).firstValue()).isEqualTo(0.25f);
        assertThat(stored(local).model()).isEqualTo("bge-m3");
        assertThat(stored(local).dimensions()).isEqualTo(1024);
        assertThat(stored(local).vectorDimensions()).isEqualTo(1024);
        assertThat(stored(local).firstValue()).isEqualTo(0.5f);
        assertThat(jdbc.queryForObject("""
                SELECT format_type(a.atttypid, a.atttypmod)
                  FROM pg_attribute a
                  JOIN pg_class c ON c.oid = a.attrelid
                 WHERE c.relname = 'preference_memory_embeddings'
                   AND a.attname = 'embedding'
                """, String.class)).isEqualTo("vector");

        assertThatThrownBy(() -> EmbeddingVector.of(MODEL, localValues, 1536))
                .isInstanceOf(PreferenceEmbeddingException.class)
                .hasFieldOrPropertyWithValue("errorCode", "DIMENSION_MISMATCH");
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

    private int countFor(PreferenceMemory memory) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memory_embeddings WHERE memory_id = ?",
                Integer.class, memory.getId().value().value());
        return count == null ? 0 : count;
    }

    private StoredEmbedding stored(PreferenceMemory memory) {
        return jdbc.queryForObject("""
                SELECT memory_id, user_id, embedding_model, dimensions, content_hash, indexed_at,
                       vector_dims(embedding) AS vector_dimensions,
                       (embedding::real[])[1] AS first_value
                  FROM preference_memory_embeddings
                 WHERE memory_id = ?
                """, (rs, row) -> new StoredEmbedding(
                rs.getObject("memory_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("embedding_model"),
                rs.getInt("dimensions"),
                rs.getString("content_hash"),
                rs.getTimestamp("indexed_at").toInstant(),
                rs.getInt("vector_dimensions"),
                rs.getFloat("first_value")), memory.getId().value().value());
    }

    private static EmbeddingVector vector(float first) {
        float[] values = new float[1536];
        values[0] = first;
        return EmbeddingVector.of(MODEL, values, 1536);
    }

    private static PGobject vectorParameter(EmbeddingVector vector) {
        float[] values = vector.values();
        StringBuilder literal = new StringBuilder();
        literal.append('[');
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                literal.append(',');
            }
            literal.append(values[i]);
        }
        literal.append(']');
        try {
            PGobject parameter = new PGobject();
            parameter.setType("vector");
            parameter.setValue(literal.toString());
            return parameter;
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private record StoredEmbedding(
            UUID memoryId,
            UUID userId,
            String model,
            int dimensions,
            String contentHash,
            java.time.Instant indexedAt,
            int vectorDimensions,
            float firstValue) {
    }
}
