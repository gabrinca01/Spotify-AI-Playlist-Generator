package com.gabriele.spotifyai.infrastructure.evaluation;

import com.gabriele.spotifyai.application.dto.result.PreferenceIndexingOutcome;
import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.port.in.IndexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalCase;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalMemory;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalQueryResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Case-isolated retrieval evaluation")
class CaseIsolatedRetrievalSubjectTest {

    private final UserId userId = UserId.generate();

    @Test
    @DisplayName("shouldSearchOnlyTheMemoriesBelongingToTheCurrentCase")
    void shouldSearchOnlyTheMemoriesBelongingToTheCurrentCase() {
        MemoryList store = new MemoryList();
        CaseIsolatedRetrievalSubject subject = subject(store, store::searchAll);

        subject.retrieve(caseOf("study", "What should play while I study?",
                memory("study-instrumental", "I prefer instrumental music when studying.", 3)), 5);
        RetrievalQueryResult driving = subject.retrieve(caseOf("drive", "Music for a long drive.",
                memory("drive-sing", "I like upbeat songs I can sing on a road trip.", 3),
                memory("drive-study", "I prefer instrumental music when studying.", 0)), 5);

        assertThat(driving.rankedMemoryIds()).containsExactly("drive-sing", "drive-study");
        assertThat(store.rows).extracting(PreferenceMemory::getContent)
                .containsExactly(
                        "I like upbeat songs I can sing on a road trip.",
                        "I prefer instrumental music when studying.");
    }

    @Test
    @DisplayName("shouldFailWhenAPreviousCaseIsStillInTheCorpus")
    void shouldFailWhenAPreviousCaseIsStillInTheCorpus() {
        MemoryList store = new MemoryList() {
            @Override
            public int deleteAllByUserId(UserId owner) {
                return 0;
            }
        };
        CaseIsolatedRetrievalSubject subject = subject(store, store::searchAll);
        subject.retrieve(caseOf("study", "What should play while I study?",
                memory("study-instrumental", "I prefer instrumental music when studying.", 3)), 5);

        assertThatThrownBy(() -> subject.retrieve(caseOf("drive", "Music for a long drive.",
                memory("drive-sing", "I like upbeat songs I can sing on a road trip.", 3)), 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("another case");
    }

    @Test
    @DisplayName("shouldFailWhenSearchReturnsAMemoryFromOutsideTheCase")
    void shouldFailWhenSearchReturnsAMemoryFromOutsideTheCase() {
        MemoryList store = new MemoryList();
        PreferenceMemory foreign = PreferenceMemory.confirmedFromOnboarding(
                userId, "I enjoy energetic music when exercising.");
        CaseIsolatedRetrievalSubject subject = subject(store, (query, limit) -> {
            List<PreferenceMemoryMatch> matches = new ArrayList<>(store.searchAll(query, limit));
            matches.add(new PreferenceMemoryMatch(foreign.getId(), foreign.getContent(), foreign.getOrigin(), 0d));
            return matches;
        });

        assertThatThrownBy(() -> subject.retrieve(caseOf("study", "What should play while I study?",
                memory("study-instrumental", "I prefer instrumental music when studying.", 3)), 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("outside the current evaluation case");
    }

    @Test
    @DisplayName("shouldFailWhenIndexingDoesNotComplete")
    void shouldFailWhenIndexingDoesNotComplete() {
        MemoryList store = new MemoryList();
        CaseIsolatedRetrievalSubject subject = subject(
                store, store::searchAll, id -> PreferenceIndexingOutcome.NOT_FOUND);

        assertThatThrownBy(() -> subject.retrieve(caseOf("study", "What should play while I study?",
                memory("study-instrumental", "I prefer instrumental music when studying.", 3)), 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("did not complete")
                .hasMessageContaining("NOT_FOUND");
    }

    @Test
    @DisplayName("shouldFailWhenTheIndexedEmbeddingIsMissing")
    void shouldFailWhenTheIndexedEmbeddingIsMissing() {
        MemoryList store = new MemoryList();
        CaseIsolatedRetrievalSubject subject = new CaseIsolatedRetrievalSubject(
                userId,
                store,
                id -> PreferenceIndexingOutcome.INDEXED,
                (query, limit) -> store.searchAll(query, limit),
                () -> 0L,
                "bge-m3",
                1024,
                (owner, model, dimensions) -> 0L);

        assertThatThrownBy(() -> subject.retrieve(caseOf("study", "What should play while I study?",
                memory("study-instrumental", "I prefer instrumental music when studying.", 3)), 5))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("bge-m3")
                .hasMessageContaining("1024")
                .hasMessageNotContaining("I prefer instrumental music when studying.");
    }

    private CaseIsolatedRetrievalSubject subject(
            MemoryList store,
            java.util.function.BiFunction<String, Integer, List<PreferenceMemoryMatch>> search) {
        return subject(store, search, id -> PreferenceIndexingOutcome.INDEXED);
    }

    private CaseIsolatedRetrievalSubject subject(
            MemoryList store,
            java.util.function.BiFunction<String, Integer, List<PreferenceMemoryMatch>> search,
            IndexPreferenceMemoryUseCase indexing) {
        return new CaseIsolatedRetrievalSubject(
                userId,
                store,
                indexing,
                search::apply,
                () -> 0L,
                "bge-m3",
                1024,
                (owner, model, dimensions) -> store.rows.stream()
                        .filter(row -> row.getUserId().equals(owner))
                        .count());
    }

    private static RetrievalEvalCase caseOf(String id, String query, RetrievalEvalMemory... memories) {
        return new RetrievalEvalCase(id, "audit", query, List.of(memories));
    }

    private static RetrievalEvalMemory memory(String id, String content, int grade) {
        return new RetrievalEvalMemory(id, content, grade, "labelled for the audit");
    }

    private static class MemoryList implements PreferenceMemoryRepositoryPort {

        private final List<PreferenceMemory> rows = new ArrayList<>();

        @Override
        public List<PreferenceMemory> insertAll(List<PreferenceMemory> memories) {
            rows.addAll(memories);
            return List.copyOf(memories);
        }

        @Override
        public int deleteAllByUserId(UserId userId) {
            int before = rows.size();
            rows.removeIf(row -> row.getUserId().equals(userId));
            return before - rows.size();
        }

        @Override
        public long countByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
            return rows.stream()
                    .filter(row -> row.getUserId().equals(userId) && row.getConfirmationStatus() == status)
                    .count();
        }

        private List<PreferenceMemoryMatch> searchAll(String query, Integer limit) {
            return rows.stream()
                    .limit(limit == null ? rows.size() : limit)
                    .map(row -> new PreferenceMemoryMatch(row.getId(), row.getContent(), row.getOrigin(), 0d))
                    .toList();
        }

        @Override
        public List<PreferenceMemory> findByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PreferenceMemory> findByIdAndUserId(PreferenceMemoryId id, UserId userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean updateFromPending(PreferenceMemory memory) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PreferenceMemory> findById(PreferenceMemoryId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<PreferenceMemory> claimForIndexing(PreferenceMemoryId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean markIndexed(PreferenceMemoryId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean markIndexingFailed(PreferenceMemoryId id, String errorCode, Instant nextRetryAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int indexingAttempts(PreferenceMemoryId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean requeueForManualIndexing(PreferenceMemoryId id, UserId userId) {
            throw new UnsupportedOperationException();
        }
    }
}
