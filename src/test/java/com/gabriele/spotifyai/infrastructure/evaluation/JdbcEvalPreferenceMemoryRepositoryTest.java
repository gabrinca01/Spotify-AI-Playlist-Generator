package com.gabriele.spotifyai.infrastructure.evaluation;

import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.port.in.SearchPreferenceMemoriesUseCase;
import com.gabriele.spotifyai.application.preference.EmbeddingVector;
import com.gabriele.spotifyai.application.preference.RetrievalRuntimeSettings;
import com.gabriele.spotifyai.application.preference.IndexingRetryPolicy;
import com.gabriele.spotifyai.application.preference.PreferenceContentHasher;
import com.gabriele.spotifyai.application.service.IndexPreferenceMemoryService;
import com.gabriele.spotifyai.application.service.SearchPreferenceMemoriesService;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.preference.PreferenceOrigin;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalCase;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalMemory;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalQueryResult;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.PgVectorPreferenceMemoryIndexAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.PgVectorPreferenceMemorySearchAdapter;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The evaluation repository against the migrated pgvector schema.
 * Embeddings are produced in-process. This test does not call Ollama or OpenAI.
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Evaluation preference memory repository")
class JdbcEvalPreferenceMemoryRepositoryTest {

    private static final String STUDY = "I prefer instrumental music when studying.";
    private static final String DRIVE = "I like upbeat songs I can sing on a road trip.";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("pgvector/pgvector:0.8.7-pg16-bookworm");

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @BeforeEach
    void emptyUsers() {
        jdbc.update("DELETE FROM users");
    }

    @Test
    @DisplayName("shouldCountOnlyTheEvaluationUsersConfirmedMemories")
    void shouldCountOnlyTheEvaluationUsersConfirmedMemories() {
        assertThat(appliedMigrations()).isEqualTo(9L);
        UserId evalUser = insertUser();
        UserId otherUser = insertUser();
        JdbcEvalPreferenceMemoryRepository repository = new JdbcEvalPreferenceMemoryRepository(jdbc);
        PgVectorPreferenceMemoryIndexAdapter index = new PgVectorPreferenceMemoryIndexAdapter(jdbc);

        PreferenceMemory first = PreferenceMemory.confirmedFromOnboarding(evalUser, STUDY);
        PreferenceMemory second = PreferenceMemory.confirmedFromOnboarding(evalUser, DRIVE);
        PreferenceMemory other = PreferenceMemory.confirmedFromOnboarding(otherUser, "I enjoy energetic music when exercising.");
        storeIndexed(repository, index, first, "bge-m3", 1024);
        storeIndexed(repository, index, second, "text-embedding-3-small", 1536);
        storeIndexed(repository, index, other, "bge-m3", 1024);

        assertThat(repository.countByUserIdAndStatus(evalUser, ConfirmationStatus.CONFIRMED)).isEqualTo(2);
        assertThat(repository.countByUserIdAndStatus(evalUser, ConfirmationStatus.PENDING)).isZero();
        assertThat(repository.countByUserIdAndStatus(otherUser, ConfirmationStatus.CONFIRMED)).isEqualTo(1);
        assertThat(repository.countIndexedEmbeddings(evalUser, "bge-m3", 1024)).isEqualTo(1);
        assertThat(repository.countIndexedEmbeddings(evalUser, "text-embedding-3-small", 1536)).isEqualTo(1);
        assertThat(repository.countIndexedEmbeddings(evalUser, "bge-m3", 1536)).isZero();

        assertThat(repository.deleteAllByUserId(evalUser)).isEqualTo(2);
        assertThat(repository.countByUserIdAndStatus(evalUser, ConfirmationStatus.CONFIRMED)).isZero();
        assertThat(repository.countIndexedEmbeddings(evalUser, "bge-m3", 1024)).isZero();
        assertThat(repository.countByUserIdAndStatus(otherUser, ConfirmationStatus.CONFIRMED)).isEqualTo(1);
        assertThat(repository.countIndexedEmbeddings(otherUser, "bge-m3", 1024)).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldReplaceThePreviousCaseAndKeepOnlyTheCurrentEmbeddings")
    void shouldReplaceThePreviousCaseAndKeepOnlyTheCurrentEmbeddings() {
        UserId evalUser = insertUser();
        JdbcEvalPreferenceMemoryRepository repository = new JdbcEvalPreferenceMemoryRepository(jdbc);
        CaseIsolatedRetrievalSubject subject = subject(evalUser, repository, realIndexing(repository));

        subject.retrieve(caseOf("study", "What should play while I study?",
                memory("study-instrumental", STUDY, 3),
                memory("study-drive", DRIVE, 0)), 5);
        assertThat(repository.countByUserIdAndStatus(evalUser, ConfirmationStatus.CONFIRMED)).isEqualTo(2);
        assertThat(repository.countIndexedEmbeddings(evalUser, "bge-m3", 1024)).isEqualTo(2);
        assertThat(indexedRows(evalUser)).isEqualTo(2);

        RetrievalQueryResult driving = subject.retrieve(caseOf("drive", "Music for a long drive.",
                memory("drive-sing", DRIVE, 3)), 5);

        assertThat(driving.rankedMemoryIds()).containsExactly("drive-sing");
        assertThat(repository.countByUserIdAndStatus(evalUser, ConfirmationStatus.CONFIRMED)).isEqualTo(1);
        assertThat(repository.countIndexedEmbeddings(evalUser, "bge-m3", 1024)).isEqualTo(1);
        assertThat(indexedRows(evalUser)).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldFailWhenIndexingLeavesTheMemoryWithoutAnEmbedding")
    void shouldFailWhenIndexingLeavesTheMemoryWithoutAnEmbedding() {
        UserId evalUser = insertUser();
        JdbcEvalPreferenceMemoryRepository repository = new JdbcEvalPreferenceMemoryRepository(jdbc);
        IndexPreferenceMemoryService indexing = new IndexPreferenceMemoryService(
                repository,
                text -> vector("bge-m3", 1024),
                (memoryId, owner, vector, contentHash) -> { },
                new IndexingRetryPolicy(3, Duration.ofSeconds(30), Duration.ofMinutes(10)),
                Clock.systemUTC());
        CaseIsolatedRetrievalSubject subject = subject(evalUser, repository, indexing);

        assertThatThrownBy(() -> subject.retrieve(caseOf("workout", "Music for a workout.",
                memory("paraphrase-workout", "I enjoy energetic music when exercising.", 3)), 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Evaluation indexing did not store a bge-m3 embedding of 1024 dimensions");
        assertThat(repository.countByUserIdAndStatus(evalUser, ConfirmationStatus.CONFIRMED)).isEqualTo(1);
        assertThat(repository.countIndexedEmbeddings(evalUser, "bge-m3", 1024)).isZero();
    }

    @Test
    @DisplayName("shouldFailWhenSearchReturnsAnIdOutsideTheCurrentCase")
    void shouldFailWhenSearchReturnsAnIdOutsideTheCurrentCase() {
        UserId evalUser = insertUser();
        JdbcEvalPreferenceMemoryRepository repository = new JdbcEvalPreferenceMemoryRepository(jdbc);
        SearchPreferenceMemoriesService realSearch = realSearch(evalUser);
        SearchPreferenceMemoriesUseCase search = (query, limit) -> {
            List<PreferenceMemoryMatch> matches = new ArrayList<>(realSearch.search(query, limit));
            matches.add(new PreferenceMemoryMatch(
                    PreferenceMemoryId.generate(), "A sentence from another case.", PreferenceOrigin.ONBOARDING, 1d));
            return matches;
        };
        CaseIsolatedRetrievalSubject subject = new CaseIsolatedRetrievalSubject(
                evalUser,
                repository,
                realIndexing(repository),
                search,
                () -> memoriesOwnedByOthers(evalUser),
                "bge-m3",
                1024,
                repository::countIndexedEmbeddings);

        assertThatThrownBy(() -> subject.retrieve(caseOf("study", "What should play while I study?",
                memory("study-instrumental", STUDY, 3)), 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Search returned a memory outside the current evaluation case");
    }

    private static CaseIsolatedRetrievalSubject subject(
            UserId evalUser,
            JdbcEvalPreferenceMemoryRepository repository,
            IndexPreferenceMemoryService indexing) {
        return new CaseIsolatedRetrievalSubject(
                evalUser,
                repository,
                indexing,
                realSearch(evalUser),
                () -> memoriesOwnedByOthers(evalUser),
                "bge-m3",
                1024,
                repository::countIndexedEmbeddings);
    }

    private static IndexPreferenceMemoryService realIndexing(JdbcEvalPreferenceMemoryRepository repository) {
        return new IndexPreferenceMemoryService(
                repository,
                text -> vector("bge-m3", 1024),
                new PgVectorPreferenceMemoryIndexAdapter(jdbc),
                new IndexingRetryPolicy(3, Duration.ofSeconds(30), Duration.ofMinutes(10)),
                Clock.systemUTC());
    }

    private static SearchPreferenceMemoriesService realSearch(UserId evalUser) {
        return new SearchPreferenceMemoriesService(
                () -> evalUser,
                () -> true,
                text -> vector("bge-m3", 1024),
                new PgVectorPreferenceMemorySearchAdapter(jdbc),
                RetrievalRuntimeSettings.embeddingOnly(null));
    }

    private static void storeIndexed(
            JdbcEvalPreferenceMemoryRepository repository,
            PgVectorPreferenceMemoryIndexAdapter index,
            PreferenceMemory memory,
            String model,
            int dimensions) {
        repository.insertAll(List.of(memory));
        assertThat(repository.claimForIndexing(memory.getId())).isPresent();
        index.upsert(memory.getId(), memory.getUserId(), vector(model, dimensions),
                PreferenceContentHasher.sha256Hex(memory.getContent()));
        assertThat(repository.markIndexed(memory.getId())).isTrue();
    }

    private static EmbeddingVector vector(String model, int dimensions) {
        float[] values = new float[dimensions];
        values[0] = 0.25f;
        return EmbeddingVector.of(model, values, dimensions);
    }

    private static UserId insertUser() {
        UserId userId = UserId.generate();
        jdbc.update("""
                INSERT INTO users (id, spotify_user_id, access_token, token_expires_at)
                VALUES (?, ?, 'eval-not-a-spotify-token', now() + interval '1 hour')
                """, userId.value().value(), "eval-retrieval-" + userId.value());
        return userId;
    }

    private static long appliedMigrations() {
        Long applied = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success", Long.class);
        return applied == null ? 0L : applied;
    }

    private static long indexedRows(UserId userId) {
        Long rows = jdbc.queryForObject("""
                SELECT count(*)
                  FROM preference_memories
                 WHERE user_id = ?
                   AND confirmation_status = 'CONFIRMED'
                   AND indexing_status = 'INDEXED'
                """, Long.class, userId.value().value());
        return rows == null ? 0L : rows;
    }

    private static long memoriesOwnedByOthers(UserId evalUser) {
        Long owned = jdbc.queryForObject(
                "SELECT count(*) FROM preference_memories WHERE user_id <> ?",
                Long.class, evalUser.value().value());
        return owned == null ? 0L : owned;
    }

    private static RetrievalEvalCase caseOf(String id, String query, RetrievalEvalMemory... memories) {
        return new RetrievalEvalCase(id, "audit", query, List.of(memories));
    }

    private static RetrievalEvalMemory memory(String id, String content, int grade) {
        return new RetrievalEvalMemory(id, content, grade, "labelled for the audit");
    }
}
