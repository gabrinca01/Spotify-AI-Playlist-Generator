package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.port.out.PreferenceMemorySearchPort;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import com.gabriele.spotifyai.domain.user.UserId;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Exact cosine search in {@code preference_memory_embeddings}.
 *
 * <p>The {@code user_id} predicate is in the SQL. Rows are joined on both
 * {@code memory_id} and {@code user_id}, and only a confirmed {@code INDEXED}
 * memory with the same embedding model and the same dimension is returned.
 * A vector from another model, or another length, is not compared. A vector left
 * behind while a memory is pending, processing or failed is therefore invisible. There is no
 * HNSW index: each user has a small set, and {@code idx_pref_emb_user_model}
 * already filters that set. The query vector is bound as a parameter and is not
 * inserted.
 */
@Component
@Profile("!test")
public class PgVectorPreferenceMemorySearchAdapter implements PreferenceMemorySearchPort {

    /**
     * Ceiling for one exact search. The public API asks for at most 10.
     * Evaluation of a labelled corpus may ask for every memory in that case, up to this limit.
     */
    public static final int INTERNAL_CANDIDATE_LIMIT = 50;

    static final String SEARCH = """
            SELECT m.id AS memory_id,
                   m.content,
                   m.origin,
                   (e.embedding <=> ?::vector) AS cosine_distance
              FROM preference_memory_embeddings e
              JOIN preference_memories m
                ON m.id = e.memory_id
               AND m.user_id = e.user_id
             WHERE e.user_id = ?
               AND m.user_id = ?
               AND m.confirmation_status = 'CONFIRMED'
               AND m.indexing_status = 'INDEXED'
               AND e.embedding_model = ?
               AND e.dimensions = ?
             ORDER BY e.embedding <=> ?::vector
             LIMIT ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public PgVectorPreferenceMemorySearchAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<PreferenceMemoryMatch> search(UserId owner, EmbeddingVector query, int limit) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(query, "query");
        if (query.dimensions() < 1) {
            throw new DataIntegrityViolationException("Embedding dimensions must be positive");
        }
        if (query.model() == null || query.model().isBlank() || query.model().length() > 64) {
            throw new DataIntegrityViolationException("Embedding model id must be 1 to 64 characters");
        }
        if (limit < 1 || limit > INTERNAL_CANDIDATE_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + INTERNAL_CANDIDATE_LIMIT);
        }
        UUID userId = owner.value().value();
        String literal = vectorLiteral(query);
        return jdbcTemplate.query(
                SEARCH,
                (rs, row) -> new PreferenceMemoryMatch(
                        PreferenceMemoryId.of(rs.getObject("memory_id", UUID.class).toString()),
                        rs.getString("content"),
                        PreferenceOrigin.valueOf(rs.getString("origin")),
                        rs.getDouble("cosine_distance")),
                literal,
                userId,
                userId,
                query.model(),
                query.dimensions(),
                literal,
                limit);
    }

    /**
     * The JDBC driver is a runtime dependency, so this module cannot name its vector type.
     * The numbers are bound as one parameter and cast in SQL.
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
