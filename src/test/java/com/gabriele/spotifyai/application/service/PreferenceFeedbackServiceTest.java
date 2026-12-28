package com.gabriele.spotifyai.application.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gabriele.spotifyai.application.dto.command.SubmitPreferenceFeedbackCommand;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.PreferenceFeedbackMetricsPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryRepositoryPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.InMemoryPreferenceMemoryRepositoryAdapter;
import com.gabriele.spotifyai.shared.exception.ConflictException;
import com.gabriele.spotifyai.shared.exception.ResourceNotFoundException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("PreferenceFeedbackService")
class PreferenceFeedbackServiceTest {

    private static final String PRIVATE_TEXT = "secret-preference-9f3a";

    private final UserId alice = UserId.generate();
    private final UserId bob = UserId.generate();

    private CurrentUserPort currentUserPort;
    private InMemoryPreferenceMemoryRepositoryAdapter memories;
    private RecordingMetrics metrics;
    private PreferenceFeedbackService service;

    @BeforeEach
    void setUp() {
        currentUserPort = mock(CurrentUserPort.class);
        memories = new InMemoryPreferenceMemoryRepositoryAdapter();
        metrics = new RecordingMetrics();
        service = new PreferenceFeedbackService(currentUserPort, memories, metrics);
    }

    @Test
    @DisplayName("shouldCountSatisfactionWithoutCreatingAMemory")
    void shouldCountSatisfactionWithoutCreatingAMemory() {
        actAs(alice);

        var positive = service.submit(new SubmitPreferenceFeedbackCommand(true, null));
        var negative = service.submit(new SubmitPreferenceFeedbackCommand(false, "   "));

        assertThat(positive.suggestion()).isEmpty();
        assertThat(negative.suggestion()).isEmpty();
        assertThat(positive.feedbackRecorded()).isTrue();
        assertThat(memories.findByUserIdAndStatus(alice, ConfirmationStatus.PENDING)).isEmpty();
        assertThat(metrics.submissions).isEqualTo(2);
        assertThat(metrics.satisfied).isEqualTo(1);
        assertThat(metrics.unsatisfied).isEqualTo(1);
        assertThat(metrics.created).isZero();
    }

    @Test
    @DisplayName("shouldCreatePendingSuggestionFromRememberThis")
    void shouldCreatePendingSuggestionFromRememberThis() {
        actAs(alice);

        var result = service.submit(new SubmitPreferenceFeedbackCommand(false, "  I prefer energetic music.  "));

        PreferenceMemory suggestion = result.suggestion().orElseThrow();
        assertThat(suggestion.getConfirmationStatus()).isEqualTo(ConfirmationStatus.PENDING);
        assertThat(suggestion.getContent()).isEqualTo("I prefer energetic music.");
        assertThat(suggestion.getUserId()).isEqualTo(alice);
        assertThat(suggestion.getConfirmedAt()).isNull();
        assertThat(metrics.created).isEqualTo(1);
        assertThat(metrics.unsatisfied).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldRejectOverlongRememberThisWithoutEchoingIt")
    void shouldRejectOverlongRememberThisWithoutEchoingIt() {
        actAs(alice);
        String overlong = "private".repeat(100);

        assertThatThrownBy(() -> service.submit(new SubmitPreferenceFeedbackCommand(true, overlong)))
                .isInstanceOf(ValidationException.class)
                .hasMessageNotContaining("private");
        assertThat(metrics.submissions).isZero();
        assertThat(memories.findByUserIdAndStatus(alice, ConfirmationStatus.PENDING)).isEmpty();
    }

    @Test
    @DisplayName("shouldReusePendingDuplicateAndSkipTextAlreadyConfirmed")
    void shouldReusePendingDuplicateAndSkipTextAlreadyConfirmed() {
        actAs(alice);
        PreferenceMemory confirmed = PreferenceMemory.confirmedFromOnboarding(alice, "I like jazz.");
        memories.insertAll(java.util.List.of(confirmed));

        var alreadySaved = service.submit(new SubmitPreferenceFeedbackCommand(true, "i  like   jazz."));
        var created = service.submit(new SubmitPreferenceFeedbackCommand(true, "I prefer mornings."));
        var reused = service.submit(new SubmitPreferenceFeedbackCommand(false, "i prefer mornings."));

        assertThat(alreadySaved.suggestion()).isEmpty();
        assertThat(reused.suggestion().orElseThrow().getId()).isEqualTo(created.suggestion().orElseThrow().getId());
        assertThat(memories.findByUserIdAndStatus(alice, ConfirmationStatus.PENDING)).hasSize(1);
        assertThat(metrics.created).isEqualTo(1);
        assertThat(metrics.submissions).isEqualTo(3);
    }

    @Test
    @DisplayName("shouldAllowANewSuggestionAfterTheSameTextWasRejected")
    void shouldAllowANewSuggestionAfterTheSameTextWasRejected() {
        actAs(alice);
        PreferenceMemory suggestion = service.submit(
                new SubmitPreferenceFeedbackCommand(true, "More instrumental music.")).suggestion().orElseThrow();
        service.reject(suggestion.getId());

        var again = service.submit(new SubmitPreferenceFeedbackCommand(true, "More instrumental music."));

        assertThat(again.suggestion().orElseThrow().getId()).isNotEqualTo(suggestion.getId());
        assertThat(again.suggestion().orElseThrow().getConfirmationStatus()).isEqualTo(ConfirmationStatus.PENDING);
        assertThat(metrics.created).isEqualTo(2);
        assertThat(metrics.rejected).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldConfirmAndRejectOnlyPendingSuggestionsOfTheOwner")
    void shouldConfirmAndRejectOnlyPendingSuggestionsOfTheOwner() {
        actAs(alice);
        PreferenceMemory toConfirm = submitRemember("Confirm me.");
        PreferenceMemory toReject = submitRemember("Reject me.");

        PreferenceMemory confirmed = service.confirm(toConfirm.getId());
        service.reject(toReject.getId());

        assertThat(confirmed.getConfirmationStatus()).isEqualTo(ConfirmationStatus.CONFIRMED);
        assertThat(confirmed.getConfirmedAt()).isNotNull();
        assertThat(memories.findByUserIdAndStatus(alice, ConfirmationStatus.CONFIRMED))
                .extracting(PreferenceMemory::getContent).containsExactly("Confirm me.");
        assertThat(memories.findByUserIdAndStatus(alice, ConfirmationStatus.REJECTED))
                .extracting(PreferenceMemory::getContent).containsExactly("Reject me.");
        assertThat(service.listPending()).isEmpty();
        assertThat(metrics.confirmed).isEqualTo(1);
        assertThat(metrics.rejected).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldTreatRepeatedConfirmAndRejectAsIdempotent")
    void shouldTreatRepeatedConfirmAndRejectAsIdempotent() {
        actAs(alice);
        PreferenceMemory suggestion = submitRemember("Keep this.");

        PreferenceMemory first = service.confirm(suggestion.getId());
        PreferenceMemory second = service.confirm(suggestion.getId());
        service.reject(submitRemember("Drop this.").getId());
        service.reject(memories.findByUserIdAndStatus(alice, ConfirmationStatus.REJECTED).get(0).getId());

        assertThat(second.getConfirmedAt()).isEqualTo(first.getConfirmedAt());
        assertThat(metrics.confirmed).isEqualTo(1);
        assertThat(metrics.rejected).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldRejectOppositeLifecycleTransitions")
    void shouldRejectOppositeLifecycleTransitions() {
        actAs(alice);
        PreferenceMemory confirmed = service.confirm(submitRemember("Already confirmed.").getId());
        PreferenceMemory rejectedId = submitRemember("Already rejected.");
        service.reject(rejectedId.getId());

        assertThatThrownBy(() -> service.confirm(rejectedId.getId())).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.reject(confirmed.getId())).isInstanceOf(ConflictException.class);
        assertThat(memories.findByIdAndUserId(rejectedId.getId(), alice).orElseThrow().getConfirmationStatus())
                .isEqualTo(ConfirmationStatus.REJECTED);
        assertThat(metrics.confirmed).isEqualTo(1);
        assertThat(metrics.rejected).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldHideAnotherUsersSuggestions")
    void shouldHideAnotherUsersSuggestions() {
        actAs(alice);
        PreferenceMemory alices = submitRemember("Alice only.");
        actAs(bob);

        assertThat(service.listPending()).isEmpty();
        assertThatThrownBy(() -> service.confirm(alices.getId())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.reject(alices.getId())).isInstanceOf(ResourceNotFoundException.class);
        assertThat(memories.findByIdAndUserId(alices.getId(), alice).orElseThrow().getConfirmationStatus())
                .isEqualTo(ConfirmationStatus.PENDING);
    }

    @Test
    @DisplayName("shouldRefuseConfirmationBeyondTheConfirmedMemoryCap")
    void shouldRefuseConfirmationBeyondTheConfirmedMemoryCap() {
        actAs(alice);
        memories.insertAll(IntStream.range(0, ManagePreferenceProfileService.MAX_CONFIRMED_MEMORIES)
                .mapToObj(i -> PreferenceMemory.confirmedFromOnboarding(alice, "Saved preference " + i))
                .toList());
        PreferenceMemory pending = submitRemember("One more preference.");

        assertThatThrownBy(() -> service.confirm(pending.getId())).isInstanceOf(ValidationException.class);
        assertThat(memories.findByIdAndUserId(pending.getId(), alice).orElseThrow().getConfirmationStatus())
                .isEqualTo(ConfirmationStatus.PENDING);
        assertThat(metrics.confirmed).isZero();
        assertThat(metrics.created).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldNotLogPreferenceText")
    void shouldNotLogPreferenceText() {
        actAs(alice);
        Logger logger = (Logger) LoggerFactory.getLogger(PreferenceFeedbackService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            PreferenceMemory suggestion = service.submit(
                    new SubmitPreferenceFeedbackCommand(true, PRIVATE_TEXT)).suggestion().orElseThrow();
            service.confirm(suggestion.getId());
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).isNotEmpty();
        assertThat(appender.list).allSatisfy(event ->
                assertThat(event.getFormattedMessage()).doesNotContain(PRIVATE_TEXT));
    }

    @Test
    @DisplayName("shouldTreatALostInsertRaceAsTheExistingSuggestion")
    void shouldTreatALostInsertRaceAsTheExistingSuggestion() {
        actAs(alice);
        PreferenceMemory existing = PreferenceMemory.suggestedFromFeedback(alice, "I prefer mornings.");
        var racing = new PreferenceFeedbackService(currentUserPort, new RaceLosingRepository(existing), metrics);

        var result = racing.submit(new SubmitPreferenceFeedbackCommand(true, "I prefer mornings."));

        assertThat(result.suggestion().orElseThrow().getId()).isEqualTo(existing.getId());
        assertThat(metrics.created).isZero();
        assertThat(metrics.submissions).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldReportMissingSuggestionsAsNotFound")
    void shouldReportMissingSuggestionsAsNotFound() {
        actAs(alice);

        assertThatThrownBy(() -> service.confirm(PreferenceMemoryId.generate()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.reject(PreferenceMemoryId.generate()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private PreferenceMemory submitRemember(String text) {
        return service.submit(new SubmitPreferenceFeedbackCommand(true, text)).suggestion().orElseThrow();
    }

    private void actAs(UserId userId) {
        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
    }

    private static final class RaceLosingRepository implements PreferenceMemoryRepositoryPort {
        private final PreferenceMemory existing;
        private int lookups;

        private RaceLosingRepository(PreferenceMemory existing) {
            this.existing = existing;
        }

        @Override
        public List<PreferenceMemory> insertAll(List<PreferenceMemory> memories) {
            throw new DataIntegrityViolationException("duplicate preference text");
        }

        @Override
        public List<PreferenceMemory> findByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
            lookups++;
            if (lookups < 3 || status != ConfirmationStatus.PENDING) {
                return List.of();
            }
            return List.of(existing);
        }

        @Override
        public long countByUserIdAndStatus(UserId userId, ConfirmationStatus status) {
            return 0;
        }

        @Override
        public Optional<PreferenceMemory> findByIdAndUserId(PreferenceMemoryId id, UserId userId) {
            return Optional.empty();
        }

        @Override
        public boolean updateFromPending(PreferenceMemory memory) {
            return false;
        }

        @Override
        public int deleteAllByUserId(UserId userId) {
            return 0;
        }

        @Override
        public Optional<PreferenceMemory> findById(PreferenceMemoryId id) {
            return Optional.empty();
        }

        @Override
        public Optional<PreferenceMemory> claimForIndexing(PreferenceMemoryId id) {
            return Optional.empty();
        }

        @Override
        public boolean markIndexed(PreferenceMemoryId id) {
            return false;
        }

        @Override
        public boolean markIndexingFailed(PreferenceMemoryId id, String errorCode, java.time.Instant nextRetryAt) {
            return false;
        }

        @Override
        public int indexingAttempts(PreferenceMemoryId id) {
            return 0;
        }

        @Override
        public boolean requeueForManualIndexing(PreferenceMemoryId id, UserId userId) {
            return false;
        }
    }

    private static final class RecordingMetrics implements PreferenceFeedbackMetricsPort {
        private int submissions;
        private int satisfied;
        private int unsatisfied;
        private int created;
        private int confirmed;
        private int rejected;

        @Override
        public void recordSubmission(boolean isSatisfied) {
            submissions++;
            if (isSatisfied) {
                satisfied++;
            } else {
                unsatisfied++;
            }
        }

        @Override
        public void recordSuggestionCreated() {
            created++;
        }

        @Override
        public void recordSuggestionConfirmed() {
            confirmed++;
        }

        @Override
        public void recordSuggestionRejected() {
            rejected++;
        }
    }
}
