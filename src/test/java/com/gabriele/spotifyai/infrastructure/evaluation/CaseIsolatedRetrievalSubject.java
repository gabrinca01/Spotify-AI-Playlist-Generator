package com.gabriele.spotifyai.infrastructure.evaluation;

import com.gabriele.spotifyai.application.dto.result.PreferenceIndexingOutcome;
import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.port.in.IndexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.in.SearchPreferenceMemoriesUseCase;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalCase;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalMemory;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalEvalSubject;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalHit;
import com.gabriele.spotifyai.evaluation.retrieval.RetrievalQueryResult;
import com.gabriele.spotifyai.domain.user.UserId;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Replaces the evaluation user's corpus with one labelled case, then searches.
 *
 * <p>Dataset cases are independent. The same sentence can be relevant in one case
 * and irrelevant in another, so memories from a previous case must not remain.
 * Deleting the user removes those rows, and the embedding foreign key removes
 * their vectors. A result whose id is not in the current case fails the run.
 */
final class CaseIsolatedRetrievalSubject implements RetrievalEvalSubject {

    private final UserId userId;
    private final PreferenceMemoryRepositoryPort memories;
    private final IndexPreferenceMemoryUseCase indexing;
    private final SearchPreferenceMemoriesUseCase search;
    private final LongSupplier memoriesOwnedByOtherUsers;
    private final String embeddingModel;
    private final int embeddingDimensions;
    private final EvalIndexedCorpus indexedCorpus;

    CaseIsolatedRetrievalSubject(
            UserId userId,
            PreferenceMemoryRepositoryPort memories,
            IndexPreferenceMemoryUseCase indexing,
            SearchPreferenceMemoriesUseCase search,
            LongSupplier memoriesOwnedByOtherUsers,
            String embeddingModel,
            int embeddingDimensions,
            EvalIndexedCorpus indexedCorpus) {
        this.userId = userId;
        this.memories = memories;
        this.indexing = indexing;
        this.search = search;
        this.memoriesOwnedByOtherUsers = memoriesOwnedByOtherUsers;
        if (embeddingModel == null || embeddingModel.isBlank()) {
            throw new IllegalArgumentException("embeddingModel");
        }
        if (embeddingDimensions < 1) {
            throw new IllegalArgumentException("embeddingDimensions");
        }
        this.embeddingModel = embeddingModel;
        this.embeddingDimensions = embeddingDimensions;
        this.indexedCorpus = indexedCorpus;
    }

    @Override
    public RetrievalQueryResult retrieve(RetrievalEvalCase evalCase, int limit) {
        memories.deleteAllByUserId(userId);
        Map<String, String> labelById = new LinkedHashMap<>();
        List<PreferenceMemory> stored = new ArrayList<>();
        for (RetrievalEvalMemory memory : evalCase.memories()) {
            PreferenceMemory row = PreferenceMemory.confirmedFromOnboarding(userId, memory.content());
            labelById.put(row.getId().value().toString(), memory.id());
            stored.add(row);
        }
        memories.insertAll(stored);
        for (PreferenceMemory row : stored) {
            PreferenceIndexingOutcome outcome = indexing.index(row.getId());
            if (outcome != PreferenceIndexingOutcome.INDEXED) {
                throw new IllegalStateException("Evaluation indexing did not complete: " + outcome);
            }
        }
        long present = memories.countByUserIdAndStatus(userId, ConfirmationStatus.CONFIRMED);
        if (present != stored.size()) {
            throw new IllegalStateException("Evaluation corpus contains memories from another case");
        }
        long indexed = indexedCorpus.count(userId, embeddingModel, embeddingDimensions);
        if (indexed != stored.size()) {
            throw new IllegalStateException(
                    "Evaluation indexing did not store a " + embeddingModel
                            + " embedding of " + embeddingDimensions + " dimensions");
        }
        if (memoriesOwnedByOtherUsers.getAsLong() > 0) {
            throw new IllegalStateException("Evaluation saw preference rows it does not own");
        }
        Instant started = Instant.now();
        List<PreferenceMemoryMatch> matches = search.search(evalCase.query(), limit);
        Duration latency = Duration.between(started, Instant.now());
        List<RetrievalHit> hits = new ArrayList<>();
        for (PreferenceMemoryMatch match : matches) {
            String label = labelById.get(match.memoryId().value().toString());
            if (label == null) {
                throw new IllegalStateException("Search returned a memory outside the current evaluation case");
            }
            hits.add(new RetrievalHit(label, match.cosineDistance()));
        }
        return new RetrievalQueryResult(hits, latency);
    }
}
