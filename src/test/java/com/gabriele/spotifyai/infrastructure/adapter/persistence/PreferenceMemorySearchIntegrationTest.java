package com.gabriele.spotifyai.infrastructure.adapter.persistence;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.preference.CosineDistanceFilter;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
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

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Exact user-scoped cosine search against pgvector. Vectors are written directly.
 * No embedding provider is called.
 */
@Import({
        PgVectorPreferenceMemorySearchAdapter.class,
        PgVectorPreferenceMemoryIndexAdapter.class,
        PreferenceMemoryRepositoryAdapter.class,
        PreferencePersistenceMapper.class
})
@TestPropertySource(properties = "app.preferences.retrieval.search-tests=true")
@DisplayName("Preference memory semantic search")
class PreferenceMemorySearchIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final String MODEL = "text-embedding-3-small";
    private static final String OTHER_MODEL = "other-embedding-model";
    private static final String HASH = "a".repeat(64);

    @Autowired
    private PgVectorPreferenceMemorySearchAdapter search;

    @Autowired
    private PgVectorPreferenceMemoryIndexAdapter index;

    @Autowired
    private PreferenceMemoryRepositoryAdapter memories;

    @Autowired
    private com.gabriele.spotifyai.infrastructure.adapter.persistence.repository.UserJpaRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("shouldReturnOnlyTheAuthenticatedUsersMemoriesInCosineOrder")
    void shouldReturnOnlyTheAuthenticatedUsersMemoriesInCosineOrder() {
        UserId alice = persistedUser();
        UserId bob = persistedUser();
        PreferenceMemory close = indexed(alice, "Alice enjoys energetic music.", axis(0, 1f), MODEL);
        PreferenceMemory medium = indexed(alice, "Alice enjoys acoustic sets.", axis(1, 1f), MODEL);
        PreferenceMemory far = indexed(alice, "Alice enjoys slow ballads.", axis(0, -1f), MODEL);
        PreferenceMemory bobs = indexed(bob, "Bob enjoys energetic music.", axis(0, 1f), MODEL);
        int embeddingsBefore = embeddingCount();

        List<PreferenceMemoryMatch> results = search.search(alice, axis(0, 1f), 10);

        assertThat(results).extracting(PreferenceMemoryMatch::memoryId)
                .containsExactly(close.getId(), medium.getId(), far.getId())
                .doesNotContain(bobs.getId());
        assertThat(results).extracting(PreferenceMemoryMatch::content)
                .containsExactly(
                        "Alice enjoys energetic music.",
                        "Alice enjoys acoustic sets.",
                        "Alice enjoys slow ballads.");
        assertThat(results).extracting(PreferenceMemoryMatch::origin)
                .containsOnly(PreferenceOrigin.ONBOARDING);
        assertThat(results.get(0).cosineDistance()).isCloseTo(0d, within(0.000_1d));
        assertThat(results.get(1).cosineDistance()).isCloseTo(1d, within(0.000_1d));
        assertThat(results.get(2).cosineDistance()).isCloseTo(2d, within(0.000_1d));
        assertThat(CosineDistanceFilter.apply(results, 0d))
                .extracting(PreferenceMemoryMatch::memoryId)
                .containsExactly(close.getId());
        assertThat(search.search(bob, axis(0, 1f), 10))
                .extracting(PreferenceMemoryMatch::memoryId)
                .containsExactly(bobs.getId());
        assertThat(embeddingCount()).isEqualTo(embeddingsBefore);
    }

    @Test
    @DisplayName("shouldRespectTheResultLimit")
    void shouldRespectTheResultLimit() {
        UserId alice = persistedUser();
        PreferenceMemory close = indexed(alice, "Alice enjoys energetic music.", axis(0, 1f), MODEL);
        indexed(alice, "Alice enjoys acoustic sets.", axis(1, 1f), MODEL);

        assertThat(search.search(alice, axis(0, 1f), 1))
                .extracting(PreferenceMemoryMatch::memoryId)
                .containsExactly(close.getId());
    }

    @Test
    @DisplayName("shouldExcludeSuggestionsRejectedAndNotIndexedMemories")
    void shouldExcludeSuggestionsRejectedAndNotIndexedMemories() {
        UserId alice = persistedUser();
        PreferenceMemory visible = indexed(alice, "Alice enjoys energetic music.", axis(0, 1f), MODEL);
        PreferenceMemory pending = confirmed(alice, "Alice is still waiting.");
        index.upsert(pending.getId(), alice, axis(0, 1f), HASH);
        PreferenceMemory processing = confirmed(alice, "Alice is being indexed.");
        index.upsert(processing.getId(), alice, axis(0, 1f), HASH);
        assertThat(memories.claimForIndexing(processing.getId())).isPresent();
        PreferenceMemory failed = confirmed(alice, "Alice failed to index.");
        index.upsert(failed.getId(), alice, axis(0, 1f), HASH);
        assertThat(memories.claimForIndexing(failed.getId())).isPresent();
        assertThat(memories.markIndexingFailed(failed.getId(), "PROVIDER_UNAVAILABLE", null)).isTrue();
        PreferenceMemory suggestion = memories.insertAll(List.of(
                PreferenceMemory.suggestedFromFeedback(alice, "Alice might like jazz."))).get(0);
        index.upsert(suggestion.getId(), alice, axis(0, 1f), HASH);
        PreferenceMemory rejected = memories.insertAll(List.of(
                PreferenceMemory.suggestedFromFeedback(alice, "Alice rejected this."))).get(0);
        assertThat(memories.updateFromPending(rejected.reject())).isTrue();
        index.upsert(rejected.getId(), alice, axis(0, 1f), HASH);

        assertThat(search.search(alice, axis(0, 1f), 10))
                .extracting(PreferenceMemoryMatch::memoryId)
                .containsExactly(visible.getId());
    }

    @Test
    @DisplayName("shouldHideAVectorWhileItsMemoryIsWaitingToBeReindexed")
    void shouldHideAVectorWhileItsMemoryIsWaitingToBeReindexed() {
        UserId alice = persistedUser();
        PreferenceMemory stale = indexed(alice, "Alice enjoys energetic music.", axis(0, 1f), MODEL);
        assertThat(memories.requeueForManualIndexing(stale.getId(), alice)).isTrue();
        assertThat(embeddingCountFor(stale)).isEqualTo(1);

        assertThat(search.search(alice, axis(0, 1f), 10)).isEmpty();
    }

    @Test
    @DisplayName("shouldNotMixEmbeddingModels")
    void shouldNotMixEmbeddingModels() {
        UserId alice = persistedUser();
        PreferenceMemory current = indexed(alice, "Alice enjoys energetic music.", axis(0, 1f), MODEL);
        indexed(alice, "Alice has an old model.", axis(0, 1f), OTHER_MODEL);

        assertThat(search.search(alice, axis(0, 1f), 10))
                .extracting(PreferenceMemoryMatch::memoryId)
                .containsExactly(current.getId());
        assertThat(search.search(alice, EmbeddingVector.of(OTHER_MODEL, axis(0, 1f).values(), 1536), 10))
                .extracting(PreferenceMemoryMatch::content)
                .containsExactly("Alice has an old model.");
    }

    @Test
    @DisplayName("shouldNotCompareAVectorOfADifferentLength")
    void shouldNotCompareAVectorOfADifferentLength() {
        UserId alice = persistedUser();
        PreferenceMemory wide = indexed(alice, "Alice enjoys energetic music.", axis(0, 1f), MODEL);
        PreferenceMemory local = confirmed(alice, "Alice likes a local embedding.");
        float[] compact = new float[1024];
        compact[0] = 1f;
        assertThat(memories.claimForIndexing(local.getId())).isPresent();
        assertThat(memories.markIndexed(local.getId())).isTrue();
        index.upsert(local.getId(), alice, EmbeddingVector.of(MODEL, compact, 1024), HASH);

        assertThat(search.search(alice, axis(0, 1f), 10))
                .extracting(PreferenceMemoryMatch::memoryId)
                .containsExactly(wide.getId());
        assertThat(search.search(alice, EmbeddingVector.of(MODEL, compact, 1024), 10))
                .extracting(PreferenceMemoryMatch::memoryId)
                .containsExactly(local.getId());
    }

    @Test
    @DisplayName("shouldReturnNothingWhenTheUserHasNoIndexedMemories")
    void shouldReturnNothingWhenTheUserHasNoIndexedMemories() {
        UserId alice = persistedUser();
        UserId bob = persistedUser();
        indexed(bob, "Bob enjoys energetic music.", axis(0, 1f), MODEL);

        assertThat(search.search(alice, axis(0, 1f), 10)).isEmpty();
    }

    @Test
    @DisplayName("shouldFilterWithTheExistingUserAndModelIndex")
    void shouldFilterWithTheExistingUserAndModelIndex() {
        UserId alice = persistedUser();
        indexed(alice, "Alice enjoys energetic music.", axis(0, 1f), MODEL);
        assertThat(PgVectorPreferenceMemorySearchAdapter.SEARCH)
                .contains("e.user_id = ?")
                .contains("m.user_id = ?")
                .contains("m.confirmation_status = 'CONFIRMED'")
                .contains("m.indexing_status = 'INDEXED'")
                .contains("e.embedding_model = ?")
                .contains("e.dimensions = ?");

        jdbc.execute("SET LOCAL enable_seqscan = off");
        String plan = String.join("\n", jdbc.query(
                "EXPLAIN (ANALYZE, FORMAT TEXT) " + PgVectorPreferenceMemorySearchAdapter.SEARCH,
                (rs, row) -> rs.getString(1),
                vectorLiteral(axis(0, 1f)),
                alice.value().value(),
                alice.value().value(),
                MODEL,
                1536,
                vectorLiteral(axis(0, 1f)),
                5));

        assertThat(plan).contains("idx_pref_emb_user_model");
    }

    private PreferenceMemory indexed(UserId owner, String text, EmbeddingVector vector, String model) {
        PreferenceMemory memory = confirmed(owner, text);
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.markIndexed(memory.getId())).isTrue();
        EmbeddingVector stored = MODEL.equals(model)
                ? vector
                : EmbeddingVector.of(model, vector.values(), 1536);
        index.upsert(memory.getId(), owner, stored, HASH);
        return memory;
    }

    private PreferenceMemory confirmed(UserId userId, String text) {
        return memories.insertAll(List.of(PreferenceMemory.confirmedFromOnboarding(userId, text))).get(0);
    }

    private UserId persistedUser() {
        UserEntity saved = users.saveAndFlush(UserEntity.builder()
                .spotifyUserId("spotify-" + UUID.randomUUID())
                .accessToken("encrypted-access-placeholder")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .build());
        return new UserId(new DomainId(saved.getId()));
    }

    private int embeddingCount() {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM preference_memory_embeddings", Integer.class);
        return count == null ? 0 : count;
    }

    private int embeddingCountFor(PreferenceMemory memory) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memory_embeddings WHERE memory_id = ?",
                Integer.class, memory.getId().value().value());
        return count == null ? 0 : count;
    }

    private static EmbeddingVector axis(int index, float sign) {
        float[] values = new float[1536];
        values[index] = sign;
        return EmbeddingVector.of(MODEL, values, 1536);
    }

    private static String vectorLiteral(EmbeddingVector vector) {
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
        return literal.toString();
    }
}
