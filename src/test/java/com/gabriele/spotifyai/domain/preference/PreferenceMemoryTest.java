package com.gabriele.spotifyai.domain.preference;

import com.gabriele.spotifyai.domain.user.UserId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("PreferenceMemory")
class PreferenceMemoryTest {

    private final UserId userId = UserId.generate();

    @Test
    @DisplayName("shouldConfirmOnboardingTextImmediately")
    void shouldConfirmOnboardingTextImmediately() {
        var memory = PreferenceMemory.confirmedFromOnboarding(userId, "I enjoy atmospheric music.");

        assertThat(memory.getConfirmationStatus()).isEqualTo(ConfirmationStatus.CONFIRMED);
        assertThat(memory.getIndexingStatus()).isEqualTo(IndexingStatus.PENDING);
        assertThat(memory.getOrigin()).isEqualTo(PreferenceOrigin.ONBOARDING);
        assertThat(memory.getConfirmedAt()).isNotNull();
        assertThat(memory.isConfirmed()).isTrue();
    }

    @Test
    @DisplayName("shouldKeepRememberThisSuggestionPendingUntilConfirmed")
    void shouldKeepRememberThisSuggestionPendingUntilConfirmed() {
        var suggestion = PreferenceMemory.suggestedFromFeedback(userId, "I generally prefer instrumental music.");

        assertThat(suggestion.getConfirmationStatus()).isEqualTo(ConfirmationStatus.PENDING);
        assertThat(suggestion.getIndexingStatus()).isEqualTo(IndexingStatus.NOT_APPLICABLE);
        assertThat(suggestion.getOrigin()).isEqualTo(PreferenceOrigin.EXPLICIT_FEEDBACK);
        assertThat(suggestion.getConfirmedAt()).isNull();
        assertThat(suggestion.isConfirmed()).isFalse();
    }

    @Test
    @DisplayName("shouldNormalizeWhitespaceAndCompareCaseInsensitively")
    void shouldNormalizeWhitespaceAndCompareCaseInsensitively() {
        var memory = PreferenceMemory.confirmedFromOnboarding(userId, "  I like   Jazz ");

        assertThat(memory.getContent()).isEqualTo("I like Jazz");
        assertThat(memory.comparisonKey()).isEqualTo(PreferenceMemory.comparisonKey("i like jazz"));
    }

    @Test
    @DisplayName("shouldRejectBlankAndOverlongTextWithoutEchoingIt")
    void shouldRejectBlankAndOverlongTextWithoutEchoingIt() {
        String overlong = "private".repeat(100);

        assertThatThrownBy(() -> PreferenceMemory.confirmedFromOnboarding(userId, "   "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PreferenceMemory.confirmedFromOnboarding(userId, overlong))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("private");
    }

    @Test
    @DisplayName("shouldConfirmPendingSuggestionOnce")
    void shouldConfirmPendingSuggestionOnce() {
        var pending = PreferenceMemory.suggestedFromFeedback(userId, "I prefer energetic music.");

        var confirmed = pending.confirm();

        assertThat(pending.getConfirmationStatus()).isEqualTo(ConfirmationStatus.PENDING);
        assertThat(confirmed.getConfirmationStatus()).isEqualTo(ConfirmationStatus.CONFIRMED);
        assertThat(confirmed.getIndexingStatus()).isEqualTo(IndexingStatus.PENDING);
        assertThat(pending.getIndexingStatus()).isEqualTo(IndexingStatus.NOT_APPLICABLE);
        assertThat(confirmed.getConfirmedAt()).isNotNull().isEqualTo(confirmed.getUpdatedAt());
        assertThat(confirmed.getCreatedAt()).isEqualTo(pending.getCreatedAt());
        assertThat(confirmed.getId()).isEqualTo(pending.getId());
        assertThat(confirmed.confirm()).isSameAs(confirmed);
    }

    @Test
    @DisplayName("shouldRejectPendingSuggestionOnceAndRefuseOppositeTransitions")
    void shouldRejectPendingSuggestionOnceAndRefuseOppositeTransitions() {
        var pending = PreferenceMemory.suggestedFromFeedback(userId, "I prefer energetic music.");
        var confirmed = pending.confirm();

        var rejected = pending.reject();

        assertThat(rejected.getConfirmationStatus()).isEqualTo(ConfirmationStatus.REJECTED);
        assertThat(rejected.getIndexingStatus()).isEqualTo(IndexingStatus.NOT_APPLICABLE);
        assertThat(rejected.getConfirmedAt()).isNull();
        assertThat(rejected.reject()).isSameAs(rejected);
        assertThatThrownBy(confirmed::reject).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(rejected::confirm).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("shouldIndexOnlyThroughPendingProcessingAndIndexed")
    void shouldIndexOnlyThroughPendingProcessingAndIndexed() {
        var confirmed = PreferenceMemory.confirmedFromOnboarding(userId, "I enjoy atmospheric music.");
        var pending = PreferenceMemory.suggestedFromFeedback(userId, "I prefer energetic music.");

        var processing = confirmed.claimForIndexing();
        var indexed = processing.markIndexed();

        assertThat(processing.getIndexingStatus()).isEqualTo(IndexingStatus.PROCESSING);
        assertThat(processing.getContent()).isEqualTo(confirmed.getContent());
        assertThat(processing.getUserId()).isEqualTo(userId);
        assertThat(indexed.getIndexingStatus()).isEqualTo(IndexingStatus.INDEXED);
        assertThat(indexed.getConfirmationStatus()).isEqualTo(ConfirmationStatus.CONFIRMED);
        assertThat(processing.markIndexingFailed().getIndexingStatus()).isEqualTo(IndexingStatus.FAILED);
        assertThatThrownBy(confirmed::markIndexed).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(indexed::claimForIndexing).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(pending::claimForIndexing).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(pending.reject()::claimForIndexing).isInstanceOf(IllegalStateException.class);
        assertThat(indexed.requestReindex().getIndexingStatus()).isEqualTo(IndexingStatus.PENDING);
        assertThat(indexed.requestReindex().getConfirmationStatus()).isEqualTo(ConfirmationStatus.CONFIRMED);
        assertThat(processing.markIndexingFailed().requestReindex().getIndexingStatus()).isEqualTo(IndexingStatus.PENDING);
        assertThat(confirmed.requestReindex()).isSameAs(confirmed);
        assertThatThrownBy(processing::requestReindex).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(pending::requestReindex).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("shouldRejectRestoringConfirmedMemoryWithoutConfirmationTime")
    void shouldRejectRestoringConfirmedMemoryWithoutConfirmationTime() {
        var now = java.time.Instant.now();
        assertThatThrownBy(() -> PreferenceMemory.restore(PreferenceMemoryId.generate(), userId, "text",
                PreferenceOrigin.ONBOARDING, ConfirmationStatus.CONFIRMED, IndexingStatus.PENDING, now, now, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
