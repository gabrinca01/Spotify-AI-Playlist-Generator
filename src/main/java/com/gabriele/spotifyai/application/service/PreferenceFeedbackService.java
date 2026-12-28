package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.SubmitPreferenceFeedbackCommand;
import com.gabriele.spotifyai.application.dto.result.PreferenceFeedbackResult;
import com.gabriele.spotifyai.application.port.in.ManagePreferenceSuggestionsUseCase;
import com.gabriele.spotifyai.application.port.in.SubmitPreferenceFeedbackUseCase;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.PreferenceFeedbackMetricsPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.shared.exception.ConflictException;
import com.gabriele.spotifyai.shared.exception.ResourceNotFoundException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Records satisfaction feedback and the confirm/reject lifecycle of preference suggestions.
 *
 * <p>One service implements both use cases because they share the memory repository,
 * the owner lookup and the confirmed-memory cap. The use case interfaces stay separate
 * so callers depend on one responsibility.
 *
 * <p>The general feedback comment never reaches this class. Logs contain the user ID,
 * the memory ID and booleans only.
 *
 * <p>Each write method is transactional and touches only the local database. Metrics
 * are incremented after the repository call succeeds. No Spotify or embedding call
 * runs here: a confirmed memory is already durable without an embedding.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PreferenceFeedbackService implements SubmitPreferenceFeedbackUseCase, ManagePreferenceSuggestionsUseCase {

    private static final String SUGGESTION = "Preference suggestion";

    private final CurrentUserPort currentUserPort;
    private final PreferenceMemoryRepositoryPort memoryRepositoryPort;
    private final PreferenceFeedbackMetricsPort metrics;
    private PreferenceFeedbackService self;

    @Autowired(required = false)
    void setSelf(@Lazy PreferenceFeedbackService self) {
        this.self = self;
    }

    @Override
    public PreferenceFeedbackResult submit(SubmitPreferenceFeedbackCommand command) {
        try {
            return inTransaction().submitInTransaction(command);
        } catch (DataIntegrityViolationException ex) {
            log.info("Retrying feedback after a concurrent duplicate suggestion");
            return inTransaction().submitInTransaction(command);
        }
    }

    /**
     * A unique-text conflict rolls this transaction back. {@link #submit} runs it once more,
     * and the second read finds the row the other request stored.
     */
    @Transactional
    public PreferenceFeedbackResult submitInTransaction(SubmitPreferenceFeedbackCommand command) {
        UserId userId = currentUserPort.getCurrentUserId();
        Remembered remembered = remember(userId, command.rememberThis());
        metrics.recordSubmission(command.satisfied());
        if (remembered.created()) {
            metrics.recordSuggestionCreated();
        }
        log.info("Preference feedback recorded: userId={} suggestionCreated={}",
                userId.value(), remembered.created());
        return new PreferenceFeedbackResult(Optional.ofNullable(remembered.memory()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PreferenceMemory> listPending() {
        return memoryRepositoryPort.findByUserIdAndStatus(
                currentUserPort.getCurrentUserId(), ConfirmationStatus.PENDING);
    }

    @Override
    @Transactional
    public PreferenceMemory confirm(PreferenceMemoryId id) {
        UserId userId = currentUserPort.getCurrentUserId();
        PreferenceMemory current = requireOwned(id, userId);
        if (current.getConfirmationStatus() == ConfirmationStatus.CONFIRMED) {
            return current;
        }
        PreferenceMemory confirmed = transition(current::confirm);
        long confirmedCount = memoryRepositoryPort.countByUserIdAndStatus(userId, ConfirmationStatus.CONFIRMED);
        if (confirmedCount >= ManagePreferenceProfileService.MAX_CONFIRMED_MEMORIES) {
            throw new ValidationException("confirmation",
                    "at most " + ManagePreferenceProfileService.MAX_CONFIRMED_MEMORIES
                            + " saved preferences are allowed");
        }
        if (!memoryRepositoryPort.updateFromPending(confirmed)) {
            return requireStill(id, userId, ConfirmationStatus.CONFIRMED);
        }
        metrics.recordSuggestionConfirmed();
        log.info("Preference suggestion confirmed: userId={} memoryId={}", userId.value(), id.value());
        return confirmed;
    }

    @Override
    @Transactional
    public void reject(PreferenceMemoryId id) {
        UserId userId = currentUserPort.getCurrentUserId();
        PreferenceMemory current = requireOwned(id, userId);
        if (current.getConfirmationStatus() == ConfirmationStatus.REJECTED) {
            return;
        }
        PreferenceMemory rejected = transition(current::reject);
        if (!memoryRepositoryPort.updateFromPending(rejected)) {
            requireStill(id, userId, ConfirmationStatus.REJECTED);
            return;
        }
        metrics.recordSuggestionRejected();
        log.info("Preference suggestion rejected: userId={} memoryId={}", userId.value(), id.value());
    }

    /**
     * Blank text creates nothing. Text already pending is returned as-is. Text already
     * confirmed creates nothing, because the user has already approved it. Text that
     * was rejected becomes a new pending suggestion: rejection stands until a new
     * explicit request.
     */
    private Remembered remember(UserId userId, String rememberThis) {
        if (rememberThis == null || rememberThis.isBlank()) {
            return Remembered.none();
        }
        PreferenceMemory candidate;
        try {
            candidate = PreferenceMemory.suggestedFromFeedback(userId, rememberThis);
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("rememberThis", ex.getMessage());
        }
        String key = candidate.comparisonKey();
        Optional<PreferenceMemory> pending = findByKey(userId, ConfirmationStatus.PENDING, key);
        if (pending.isPresent()) {
            return Remembered.existing(pending.get());
        }
        if (findByKey(userId, ConfirmationStatus.CONFIRMED, key).isPresent()) {
            return Remembered.none();
        }
        PreferenceMemory stored = memoryRepositoryPort.insertAll(List.of(candidate)).get(0);
        return Remembered.created(stored);
    }

    private PreferenceFeedbackService inTransaction() {
        return self == null ? this : self;
    }

    private Optional<PreferenceMemory> findByKey(UserId userId, ConfirmationStatus status, String key) {
        return memoryRepositoryPort.findByUserIdAndStatus(userId, status).stream()
                .filter(memory -> memory.comparisonKey().equals(key))
                .findFirst();
    }

    private PreferenceMemory requireOwned(PreferenceMemoryId id, UserId userId) {
        return memoryRepositoryPort.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException(SUGGESTION, id.value().toString()));
    }

    /**
     * Re-reads after a lost race. Returns the memory when another request already
     * reached {@code expected}. A missing row is 404. Any other status is a conflict,
     * and the metric for this request is not incremented.
     */
    private PreferenceMemory requireStill(PreferenceMemoryId id, UserId userId, ConfirmationStatus expected) {
        PreferenceMemory current = requireOwned(id, userId);
        if (current.getConfirmationStatus() == expected) {
            return current;
        }
        throw new ConflictException("Only a pending suggestion can change status");
    }

    private static PreferenceMemory transition(Transition transition) {
        try {
            return transition.apply();
        } catch (IllegalStateException ex) {
            throw new ConflictException(ex.getMessage());
        }
    }

    @FunctionalInterface
    private interface Transition {
        PreferenceMemory apply();
    }

    private record Remembered(PreferenceMemory memory, boolean created) {
        static Remembered none() {
            return new Remembered(null, false);
        }

        static Remembered existing(PreferenceMemory memory) {
            return new Remembered(memory, false);
        }

        static Remembered created(PreferenceMemory memory) {
            return new Remembered(memory, true);
        }
    }
}
