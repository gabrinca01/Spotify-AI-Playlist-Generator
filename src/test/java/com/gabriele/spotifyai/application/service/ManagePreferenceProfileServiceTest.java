package com.gabriele.spotifyai.application.service;

import com.gabriele.spotifyai.application.dto.command.SavePreferenceProfileCommand;
import com.gabriele.spotifyai.application.port.out.CurrentUserPort;
import com.gabriele.spotifyai.domain.preference.ConfirmationStatus;
import com.gabriele.spotifyai.domain.preference.EnergyLevel;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.InMemoryPreferenceMemoryRepositoryAdapter;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.InMemoryUserPreferenceProfileRepositoryAdapter;
import com.gabriele.spotifyai.shared.exception.UnauthorizedException;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("ManagePreferenceProfileService")
class ManagePreferenceProfileServiceTest {

    private final UserId alice = UserId.generate();
    private final UserId bob = UserId.generate();

    private CurrentUserPort currentUserPort;
    private InMemoryUserPreferenceProfileRepositoryAdapter profiles;
    private InMemoryPreferenceMemoryRepositoryAdapter memories;
    private ManagePreferenceProfileService service;

    @BeforeEach
    void setUp() {
        currentUserPort = mock(CurrentUserPort.class);
        profiles = new InMemoryUserPreferenceProfileRepositoryAdapter();
        memories = new InMemoryPreferenceMemoryRepositoryAdapter();
        service = new ManagePreferenceProfileService(currentUserPort, profiles, memories);
    }

    @Test
    @DisplayName("shouldStoreProfileAndOnboardingTextForAuthenticatedUser")
    void shouldStoreProfileAndOnboardingTextForAuthenticatedUser() {
        actAs(alice);

        var result = service.saveProfile(command(List.of("indie rock"), List.of("I enjoy atmospheric music.")));

        assertThat(result.profile()).hasValueSatisfying(profile -> {
            assertThat(profile.userId()).isEqualTo(alice);
            assertThat(profile.preferences().preferredGenres()).containsExactly("indie rock");
        });
        assertThat(result.confirmedMemories()).singleElement().satisfies(memory -> {
            assertThat(memory.getUserId()).isEqualTo(alice);
            assertThat(memory.getConfirmationStatus()).isEqualTo(ConfirmationStatus.CONFIRMED);
        });
    }

    @Test
    @DisplayName("shouldReplaceProfileOnRepeatedUpdatesWithoutDuplicates")
    void shouldReplaceProfileOnRepeatedUpdatesWithoutDuplicates() {
        actAs(alice);

        var first = service.saveProfile(command(List.of("jazz"), null));
        var second = service.saveProfile(command(List.of("blues"), null));

        assertThat(second.profile()).hasValueSatisfying(profile -> {
            assertThat(profile.preferences().preferredGenres()).containsExactly("blues");
            assertThat(profile.createdAt()).isEqualTo(first.profile().orElseThrow().createdAt());
        });
    }

    @Test
    @DisplayName("shouldSkipFreeTextAlreadySavedForTheSameUser")
    void shouldSkipFreeTextAlreadySavedForTheSameUser() {
        actAs(alice);

        service.saveProfile(command(null, List.of("I like jazz.")));
        var result = service.saveProfile(command(null, List.of("  i like JAZZ. ", "I avoid ballads.")));

        assertThat(result.confirmedMemories()).extracting(PreferenceMemory::getContent)
                .containsExactly("I like jazz.", "I avoid ballads.");
    }

    @Test
    @DisplayName("shouldNotExposeAnotherUsersPreferences")
    void shouldNotExposeAnotherUsersPreferences() {
        actAs(alice);
        service.saveProfile(command(List.of("jazz"), List.of("Alice's private preference.")));

        actAs(bob);
        var bobView = service.getPreferences();

        assertThat(bobView.profile()).isEmpty();
        assertThat(bobView.confirmedMemories()).isEmpty();
    }

    @Test
    @DisplayName("shouldDeleteOnlyAuthenticatedUsersPreferences")
    void shouldDeleteOnlyAuthenticatedUsersPreferences() {
        actAs(alice);
        service.saveProfile(command(List.of("jazz"), List.of("Alice text.")));
        actAs(bob);
        service.saveProfile(command(List.of("rock"), List.of("Bob text.")));

        service.deleteAllPreferences();

        assertThat(profiles.findByUserId(bob)).isEmpty();
        assertThat(memories.findByUserIdAndStatus(bob, ConfirmationStatus.CONFIRMED)).isEmpty();
        assertThat(profiles.findByUserId(alice)).isPresent();
        assertThat(memories.findByUserIdAndStatus(alice, ConfirmationStatus.CONFIRMED)).hasSize(1);
    }

    @Test
    @DisplayName("shouldDeletePendingSuggestionsTogetherWithConfirmedMemories")
    void shouldDeletePendingSuggestionsTogetherWithConfirmedMemories() {
        actAs(alice);
        memories.insertAll(List.of(PreferenceMemory.suggestedFromFeedback(alice, "Pending suggestion.")));
        service.saveProfile(command(null, List.of("Confirmed text.")));
        assertThat(service.getPreferences().pendingSuggestionCount()).isEqualTo(1);

        service.deleteAllPreferences();

        assertThat(memories.countByUserIdAndStatus(alice, ConfirmationStatus.PENDING)).isZero();
        assertThat(memories.countByUserIdAndStatus(alice, ConfirmationStatus.CONFIRMED)).isZero();
    }

    @Test
    @DisplayName("shouldTranslateDomainRuleViolationsToValidationErrors")
    void shouldTranslateDomainRuleViolationsToValidationErrors() {
        actAs(alice);
        var invalidDecade = SavePreferenceProfileCommand.builder().preferredDecades(List.of(1995)).build();

        assertThatThrownBy(() -> service.saveProfile(invalidDecade)).isInstanceOf(ValidationException.class);
        assertThat(profiles.findByUserId(alice)).isEmpty();
    }

    @Test
    @DisplayName("shouldRejectSavingBeyondMemoryLimitWithoutPartialWrites")
    void shouldRejectSavingBeyondMemoryLimitWithoutPartialWrites() {
        actAs(alice);
        List<String> texts = IntStream.range(0, ManagePreferenceProfileService.MAX_CONFIRMED_MEMORIES)
                .mapToObj(i -> "Preference number " + i)
                .toList();
        memories.insertAll(texts.stream().map(text -> PreferenceMemory.confirmedFromOnboarding(alice, text)).toList());

        assertThatThrownBy(() -> service.saveProfile(command(List.of("jazz"), List.of("One more."))))
                .isInstanceOf(ValidationException.class);
        assertThat(profiles.findByUserId(alice)).isEmpty();
    }

    @Test
    @DisplayName("shouldRequireAuthentication")
    void shouldRequireAuthentication() {
        when(currentUserPort.getCurrentUserId()).thenThrow(new UnauthorizedException("Authentication required"));

        assertThatThrownBy(() -> service.getPreferences()).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> service.deleteAllPreferences()).isInstanceOf(UnauthorizedException.class);
    }

    private void actAs(UserId userId) {
        when(currentUserPort.getCurrentUserId()).thenReturn(userId);
    }

    private static SavePreferenceProfileCommand command(List<String> genres, List<String> freeText) {
        return SavePreferenceProfileCommand.builder()
                .preferredGenres(genres)
                .energy(EnergyLevel.MEDIUM)
                .freeTextPreferences(freeText)
                .build();
    }
}
