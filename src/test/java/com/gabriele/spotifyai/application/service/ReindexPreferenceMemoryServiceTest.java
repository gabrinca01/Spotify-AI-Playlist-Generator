package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.application.port.out.PreferenceEmbeddingPort;
import com.gabriele.spotifyai.application.port.out.PreferenceMemoryIndexPort;
import com.gabriele.spotifyai.domain.preference.IndexingStatus;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.InMemoryPreferenceMemoryRepositoryAdapter;
import com.gabriele.spotifyai.shared.exception.ConflictException;
import com.gabriele.spotifyai.shared.exception.IndexingUnavailableException;
import com.gabriele.spotifyai.shared.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("ReindexPreferenceMemoryService")
class ReindexPreferenceMemoryServiceTest {

    private final UserId alice = UserId.generate();
    private final UserId bob = UserId.generate();

    private CurrentUserPort currentUserPort;
    private InMemoryPreferenceMemoryRepositoryAdapter memories;
    private boolean indexingAvailable;
    private ReindexPreferenceMemoryService service;

    @BeforeEach
    void setUp() {
        currentUserPort = mock(CurrentUserPort.class);
        memories = new InMemoryPreferenceMemoryRepositoryAdapter();
        indexingAvailable = true;
        service = new ReindexPreferenceMemoryService(currentUserPort, memories, () -> indexingAvailable);
        when(currentUserPort.getCurrentUserId()).thenReturn(alice);
    }

    @Test
    @DisplayName("shouldRequeueAnIndexedMemory")
    void shouldRequeueAnIndexedMemory() {
        PreferenceMemory memory = indexed(alice, "I enjoy atmospheric music.");

        service.request(memory.getId());

        PreferenceMemory stored = memories.findById(memory.getId()).orElseThrow();
        assertThat(stored.getIndexingStatus()).isEqualTo(IndexingStatus.PENDING);
        assertThat(stored.getConfirmationStatus()).isEqualTo(memory.getConfirmationStatus());
        assertThat(memories.indexingAttempts(memory.getId())).isZero();
    }

    @Test
    @DisplayName("shouldRequeueAFailedMemoryAndClearItsRetry")
    void shouldRequeueAFailedMemoryAndClearItsRetry() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, "I enjoy atmospheric music."));
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.markIndexingFailed(memory.getId(), "PROVIDER_UNAVAILABLE", Instant.parse("2026-06-01T00:00:00Z")))
                .isTrue();

        service.request(memory.getId());

        assertThat(memories.findById(memory.getId()).orElseThrow().getIndexingStatus()).isEqualTo(IndexingStatus.PENDING);
        assertThat(memories.indexingAttempts(memory.getId())).isZero();
        assertThat(memories.scheduledRetryAt(memory.getId())).isNull();
    }

    @Test
    @DisplayName("shouldLeaveAPendingMemoryPending")
    void shouldLeaveAPendingMemoryPending() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, "I enjoy atmospheric music."));

        service.request(memory.getId());
        service.request(memory.getId());

        assertThat(memories.findById(memory.getId()).orElseThrow().getIndexingStatus()).isEqualTo(IndexingStatus.PENDING);
        assertThat(memories.indexingAttempts(memory.getId())).isZero();
    }

    @Test
    @DisplayName("shouldRefuseAMemoryThatIsBeingProcessed")
    void shouldRefuseAMemoryThatIsBeingProcessed() {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(alice, "I enjoy atmospheric music."));
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();

        assertThatThrownBy(() -> service.request(memory.getId())).isInstanceOf(ConflictException.class);
        assertThat(memories.findById(memory.getId()).orElseThrow().getIndexingStatus()).isEqualTo(IndexingStatus.PROCESSING);
        assertThat(memories.indexingAttempts(memory.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("shouldRefuseAnUnconfirmedSuggestion")
    void shouldRefuseAnUnconfirmedSuggestion() {
        PreferenceMemory suggestion = stored(PreferenceMemory.suggestedFromFeedback(alice, "I prefer energetic music."));

        assertThatThrownBy(() -> service.request(suggestion.getId())).isInstanceOf(ConflictException.class);
        assertThat(memories.findById(suggestion.getId()).orElseThrow().getIndexingStatus())
                .isEqualTo(IndexingStatus.NOT_APPLICABLE);
    }

    @Test
    @DisplayName("shouldRefuseARejectedMemory")
    void shouldRefuseARejectedMemory() {
        PreferenceMemory suggestion = stored(PreferenceMemory.suggestedFromFeedback(alice, "I prefer energetic music."));
        assertThat(memories.updateFromPending(suggestion.reject())).isTrue();

        assertThatThrownBy(() -> service.request(suggestion.getId())).isInstanceOf(ConflictException.class);
        assertThat(memories.findById(suggestion.getId()).orElseThrow().isConfirmed()).isFalse();
    }

    @Test
    @DisplayName("shouldHideAMemoryOwnedBySomeoneElse")
    void shouldHideAMemoryOwnedBySomeoneElse() {
        PreferenceMemory memory = indexed(bob, "Bob likes jazz.");

        assertThatThrownBy(() -> service.request(memory.getId())).isInstanceOf(ResourceNotFoundException.class);
        assertThat(memories.findById(memory.getId()).orElseThrow().getIndexingStatus()).isEqualTo(IndexingStatus.INDEXED);
    }

    @Test
    @DisplayName("shouldNotDependOnEmbeddingOrVectorPersistence")
    void shouldNotDependOnEmbeddingOrVectorPersistence() {
        assertThat(Arrays.stream(ReindexPreferenceMemoryService.class.getDeclaredFields()).map(Field::getType))
                .doesNotContain(PreferenceEmbeddingPort.class, PreferenceMemoryIndexPort.class);
    }

    @Test
    @DisplayName("shouldRefuseToQueueWhenTheWorkerIsDisabled")
    void shouldRefuseToQueueWhenTheWorkerIsDisabled() {
        indexingAvailable = false;
        PreferenceMemory memory = indexed(alice, "I enjoy atmospheric music.");

        assertThatThrownBy(() -> service.request(memory.getId())).isInstanceOf(IndexingUnavailableException.class);
        assertThat(memories.findById(memory.getId()).orElseThrow().getIndexingStatus()).isEqualTo(IndexingStatus.INDEXED);
    }

    private PreferenceMemory indexed(UserId owner, String text) {
        PreferenceMemory memory = stored(PreferenceMemory.confirmedFromOnboarding(owner, text));
        assertThat(memories.claimForIndexing(memory.getId())).isPresent();
        assertThat(memories.markIndexed(memory.getId())).isTrue();
        return memory;
    }

    private PreferenceMemory stored(PreferenceMemory memory) {
        return memories.insertAll(List.of(memory)).get(0);
    }
}
