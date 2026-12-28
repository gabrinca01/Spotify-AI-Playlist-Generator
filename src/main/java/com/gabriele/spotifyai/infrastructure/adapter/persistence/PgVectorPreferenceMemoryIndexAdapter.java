package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.port.out.PreferenceMemoryIndexPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Writes {@code preference_memory_embeddings} with parameterized SQL.
 *
 * <p>{@code memory_id} is the primary key, so a second upsert replaces the vector.
 * The update matches the stored {@code user_id}. It does not move the row to another
 * user. The composite foreign key from V8 is what makes a mismatched pair impossible.
 */
@Component
@Profile("!test")
public class PgVectorPreferenceMemoryIndexAdapter implements PreferenceMemoryIndexPort {

    private static final String UPSERT = """
            INSERT INTO preference_memory_embeddings
                (memory_id, user_id, embedding_model, dimensions, embedding, content_hash, indexed_at)
            VALUES (?, ?, ?, ?, ?::vector, ?, now())
            ON CONFLICT (memory_id) DO UPDATE
                SET embedding_model = EXCLUDED.embedding_model,
                    dimensions = EXCLUDED.dimensions,
                    embedding = EXCLUDED.embedding,
                    content_hash = EXCLUDED.content_hash,
                    indexed_at = now()
              WHERE preference_memory_embeddings.user_id = EXCLUDED.user_id
            RETURNING memory_id
            """;

    private final JdbcTemplate jdbcTemplate;

    public PgVectorPreferenceMemoryIndexAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void upsert(PreferenceMemoryId memoryId, UserId owner, EmbeddingVector vector, String contentHash) {
        Objects.requireNonNull(memoryId, "memoryId");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(vector, "vector");
        if (vector.dimensions() < 1) {
            throw new DataIntegrityViolationException("Embedding dimensions must be positive");
        }
        if (vector.model() == null || vector.model().isBlank() || vector.model().length() > 64) {
            throw new DataIntegrityViolationException("Embedding model id must be 1 to 64 characters");
        }
        String hash = normalizeHash(contentHash);

        List<UUID> stored = jdbcTemplate.query(
                UPSERT,
                (rs, row) -> rs.getObject("memory_id", UUID.class),
                memoryId.value().value(),
                owner.value().value(),
                vector.model(),
                vector.dimensions(),
                vectorLiteral(vector),
                hash);
        if (stored.isEmpty()) {
            throw new DataIntegrityViolationException(
                    "Embedding owner does not match the preference memory");
        }
    }

    private static String normalizeHash(String contentHash) {
        if (contentHash == null || !contentHash.matches("[0-9a-fA-F]{64}")) {
            throw new DataIntegrityViolationException("Content hash must be 64 hexadecimal characters");
        }
        return contentHash.toLowerCase(Locale.ROOT);
    }

    /**
     * The JDBC driver is a runtime dependency, so this module cannot name its vector type.
     * The numbers are bound as one parameter and cast in SQL. They come from a validated
     * {@link EmbeddingVector}, not from text supplied by a request.
     */
    private static String vectorLiteral(EmbeddingVector vector) {
        float[] values = vector.values();
        StringBuilder literal = new StringBuilder(values.length * 8);
        literal.append('[');
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                literal.append(',');
            }
            literal.append(values[i]);
        }
        literal.append(']');
        return literal.toString();
    }
}
