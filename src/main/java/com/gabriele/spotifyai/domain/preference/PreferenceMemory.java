package com.gabriele.spotifyai.domain.preference;

import com.gabriele.spotifyai.domain.user.UserId;
import lombok.Getter;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

/**
 * A free-text preference written by the user, e.g. "I enjoy atmospheric music and generally
 * avoid slow ballads".
 *
 * <p>This is the canonical record: derived artifacts such as embeddings can always be
 * rebuilt from it, never the other way round. Only {@link ConfirmationStatus#CONFIRMED}
 * memories may be used for personalization.
 */
@Getter
public class PreferenceMemory {

    public static final int MAX_CONTENT_LENGTH = 500;

    private final PreferenceMemoryId id;
    private final UserId userId;
    private final String content;
    private final PreferenceOrigin origin;
    private final ConfirmationStatus confirmationStatus;
    private final IndexingStatus indexingStatus;
    private final Instant createdAt;
    private final Instant updatedAt;
    private final Instant confirmedAt;

    private PreferenceMemory(
            PreferenceMemoryId id,
            UserId userId,
            String content,
            PreferenceOrigin origin,
            ConfirmationStatus confirmationStatus,
            IndexingStatus indexingStatus,
            Instant createdAt,
            Instant updatedAt,
            Instant confirmedAt) {
        this.id = Objects.requireNonNull(id, "Memory ID must not be null");
        this.userId = Objects.requireNonNull(userId, "User ID must not be null");
        this.content = normalizeContent(content);
        this.origin = Objects.requireNonNull(origin, "Origin must not be null");
        this.confirmationStatus = Objects.requireNonNull(confirmationStatus, "Confirmation status must not be null");
        this.indexingStatus = Objects.requireNonNull(indexingStatus, "Indexing status must not be null");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        this.confirmedAt = confirmedAt;
        if (confirmationStatus == ConfirmationStatus.CONFIRMED && confirmedAt == null) {
            throw new IllegalArgumentException("Confirmed memories require confirmedAt");
        }
        boolean eligible = indexingStatus != IndexingStatus.NOT_APPLICABLE;
        if (confirmationStatus == ConfirmationStatus.CONFIRMED && !eligible) {
            throw new IllegalArgumentException("Confirmed memories are eligible for indexing");
        }
        if (confirmationStatus != ConfirmationStatus.CONFIRMED && eligible) {
            throw new IllegalArgumentException("Only a confirmed memory can be indexed");
        }
    }

    /**
     * Creates a memory from onboarding free text. Submitting the onboarding form is the
     * user's explicit confirmation, so the memory is confirmed immediately.
     *
     * @param userId  authenticated owner
     * @param content text written by the user
     * @return a confirmed memory
     */
    public static PreferenceMemory confirmedFromOnboarding(UserId userId, String content) {
        Instant now = Instant.now();
        return new PreferenceMemory(PreferenceMemoryId.generate(), userId, content,
                PreferenceOrigin.ONBOARDING, ConfirmationStatus.CONFIRMED, IndexingStatus.PENDING, now, now, now);
    }

    /**
     * Creates a suggestion from the "remember this for future requests" text attached to
     * feedback. It stays pending until the user confirms it.
     *
     * @param userId  authenticated owner
     * @param content text written by the user
     * @return a pending suggestion
     */
    public static PreferenceMemory suggestedFromFeedback(UserId userId, String content) {
        Instant now = Instant.now();
        return new PreferenceMemory(PreferenceMemoryId.generate(), userId, content,
                PreferenceOrigin.EXPLICIT_FEEDBACK, ConfirmationStatus.PENDING, IndexingStatus.NOT_APPLICABLE,
                now, now, null);
    }

    /**
     * Reconstructs a memory from persistence.
     */
    public static PreferenceMemory restore(
            PreferenceMemoryId id,
            UserId userId,
            String content,
            PreferenceOrigin origin,
            ConfirmationStatus confirmationStatus,
            IndexingStatus indexingStatus,
            Instant createdAt,
            Instant updatedAt,
            Instant confirmedAt) {
        return new PreferenceMemory(id, userId, content, origin, confirmationStatus, indexingStatus,
                createdAt, updatedAt, confirmedAt);
    }

    public boolean isConfirmed() {
        return confirmationStatus == ConfirmationStatus.CONFIRMED;
    }

    /**
     * Approves a pending suggestion. Confirming an already confirmed memory returns
     * the same instance. Any other status is rejected.
     *
     * @return this memory when already confirmed, otherwise a confirmed copy
     */
    public PreferenceMemory confirm() {
        if (confirmationStatus == ConfirmationStatus.CONFIRMED) {
            return this;
        }
        if (confirmationStatus != ConfirmationStatus.PENDING) {
            throw new IllegalStateException("Only a pending suggestion can be confirmed");
        }
        Instant now = Instant.now();
        return new PreferenceMemory(id, userId, content, origin, ConfirmationStatus.CONFIRMED,
                IndexingStatus.PENDING, createdAt, now, now);
    }

    /**
     * Discards a pending suggestion. Rejecting an already rejected memory returns
     * the same instance. A confirmed memory cannot be rejected here.
     *
     * @return this memory when already rejected, otherwise a rejected copy
     */
    public PreferenceMemory reject() {
        if (confirmationStatus == ConfirmationStatus.REJECTED) {
            return this;
        }
        if (confirmationStatus != ConfirmationStatus.PENDING) {
            throw new IllegalStateException("Only a pending suggestion can be rejected");
        }
        Instant now = Instant.now();
        return new PreferenceMemory(id, userId, content, origin, ConfirmationStatus.REJECTED,
                IndexingStatus.NOT_APPLICABLE, createdAt, now, null);
    }

    /**
     * Claims a confirmed memory that is waiting to be indexed.
     * An already confirmed memory in any other indexing state is refused.
     *
     * @return a processing copy of this memory
     */
    public PreferenceMemory claimForIndexing() {
        if (confirmationStatus != ConfirmationStatus.CONFIRMED) {
            throw new IllegalStateException("Only a confirmed memory can be indexed");
        }
        if (indexingStatus != IndexingStatus.PENDING) {
            throw new IllegalStateException("Only a pending memory can be claimed for indexing");
        }
        Instant now = Instant.now();
        return new PreferenceMemory(id, userId, content, origin, confirmationStatus,
                IndexingStatus.PROCESSING, createdAt, now, confirmedAt);
    }

    /**
     * Records that the claimed memory now has a stored embedding.
     *
     * @return an indexed copy of this memory
     */
    public PreferenceMemory markIndexed() {
        if (indexingStatus != IndexingStatus.PROCESSING) {
            throw new IllegalStateException("Only a processing memory can be marked indexed");
        }
        Instant now = Instant.now();
        return new PreferenceMemory(id, userId, content, origin, confirmationStatus,
                IndexingStatus.INDEXED, createdAt, now, confirmedAt);
    }

    /**
     * Queues another indexing cycle for a confirmed memory.
     *
     * <p>An already pending memory is returned unchanged. A memory currently being
     * processed is refused, so a manual request cannot interrupt the worker.
     * {@link IndexingStatus#INDEXED} and {@link IndexingStatus#FAILED} become
     * {@link IndexingStatus#PENDING}. The repository resets {@code indexing_attempts}:
     * that counter is the current cycle's budget, not a permanent history.
     *
     * @return this memory when already pending, otherwise a pending copy
     */
    public PreferenceMemory requestReindex() {
        if (confirmationStatus != ConfirmationStatus.CONFIRMED) {
            throw new IllegalStateException("Only a confirmed preference can be reindexed");
        }
        if (indexingStatus == IndexingStatus.PENDING) {
            return this;
        }
        if (indexingStatus == IndexingStatus.PROCESSING) {
            throw new IllegalStateException("Preference indexing is already in progress");
        }
        if (indexingStatus != IndexingStatus.INDEXED && indexingStatus != IndexingStatus.FAILED) {
            throw new IllegalStateException("Only a confirmed preference can be reindexed");
        }
        Instant now = Instant.now();
        return new PreferenceMemory(id, userId, content, origin, confirmationStatus,
                IndexingStatus.PENDING, createdAt, now, confirmedAt);
    }

    /**
     * Records that the claimed attempt failed. The text stays confirmed.
     *
     * @return a failed copy of this memory
     */
    public PreferenceMemory markIndexingFailed() {
        if (indexingStatus != IndexingStatus.PROCESSING) {
            throw new IllegalStateException("Only a processing memory can be marked failed");
        }
        Instant now = Instant.now();
        return new PreferenceMemory(id, userId, content, origin, confirmationStatus,
                IndexingStatus.FAILED, createdAt, now, confirmedAt);
    }

    /**
     * Returns the content in a form suitable for duplicate detection: whitespace collapsed
     * and case folded.
     *
     * @return comparison key for this memory's text
     */
    public String comparisonKey() {
        return comparisonKey(content);
    }

    /**
     * Computes the duplicate-detection key for arbitrary user text.
     *
     * @param text user text
     * @return comparison key
     */
    public static String comparisonKey(String text) {
        return normalizeContent(text).toLowerCase(Locale.ROOT);
    }

    private static String normalizeContent(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Preference text must not be blank");
        }
        String normalized = content.trim().replaceAll("\\s+", " ");
        if (normalized.length() > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException(
                    "Preference text must be at most " + MAX_CONTENT_LENGTH + " characters");
        }
        return normalized;
    }
}
