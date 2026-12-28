package com.gabriele.spotifyai.infrastructure.web.mapper;

import com.gabriele.spotifyai.application.dto.command.SavePreferenceProfileCommand;
import com.gabriele.spotifyai.application.dto.command.SubmitPreferenceFeedbackCommand;
import com.gabriele.spotifyai.application.dto.result.PreferenceFeedbackResult;
import com.gabriele.spotifyai.application.dto.result.PreferenceMemoryMatch;
import com.gabriele.spotifyai.application.dto.result.UserPreferencesResult;
import com.gabriele.spotifyai.domain.preference.PreferenceMemory;
import com.gabriele.spotifyai.domain.preference.StructuredPreferences;
import com.gabriele.spotifyai.domain.preference.UserPreferenceProfile;
import com.gabriele.spotifyai.infrastructure.web.dto.request.SavePreferenceProfileRequest;
import com.gabriele.spotifyai.infrastructure.web.dto.request.SubmitPreferenceFeedbackRequest;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PreferenceFeedbackResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PreferenceMemorySearchResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PreferenceSuggestionResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.UserPreferencesResponse;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps preference API DTOs to application commands and results to responses.
 */
@Component
public class PreferenceWebMapper {

    /**
     * Copies satisfaction and {@code rememberThis} only. The general comment is not
     * read again after bean validation.
     */
    public SubmitPreferenceFeedbackCommand toFeedbackCommand(SubmitPreferenceFeedbackRequest request) {
        return new SubmitPreferenceFeedbackCommand(request.satisfied(), request.rememberThis());
    }

    /**
     * Copies id, text, origin and distance. The query and the vector are omitted.
     */
    public PreferenceMemorySearchResponse toSearchResponse(List<PreferenceMemoryMatch> matches) {
        return new PreferenceMemorySearchResponse(matches.stream()
                .map(match -> new PreferenceMemorySearchResponse.Result(
                        match.memoryId().value().toString(),
                        match.content(),
                        match.origin().name(),
                        match.cosineDistance()))
                .toList());
    }

    public PreferenceFeedbackResponse toFeedbackResponse(PreferenceFeedbackResult result) {
        return new PreferenceFeedbackResponse(
                result.feedbackRecorded(),
                result.suggestion()
                        .map(memory -> new PreferenceFeedbackResponse.Suggestion(
                                memory.getId().value().toString(),
                                memory.getConfirmationStatus().name()))
                        .orElse(null));
    }

    public PreferenceSuggestionResponse toSuggestion(PreferenceMemory memory) {
        return new PreferenceSuggestionResponse(
                memory.getId().value().toString(),
                memory.getContent(),
                memory.getOrigin().name(),
                memory.getConfirmationStatus().name(),
                memory.getCreatedAt(),
                memory.getConfirmedAt());
    }

    public SavePreferenceProfileCommand toCommand(SavePreferenceProfileRequest request) {
        return SavePreferenceProfileCommand.builder()
                .preferredGenres(request.preferredGenres())
                .preferredDecades(request.preferredDecades())
                .preferredMoods(request.preferredMoods())
                .energy(request.energy())
                .instrumental(request.instrumental())
                .explicitContent(request.explicitContent())
                .freeTextPreferences(request.freeTextPreferences())
                .build();
    }

    public UserPreferencesResponse toResponse(UserPreferencesResult result) {
        return new UserPreferencesResponse(
                result.profile().map(PreferenceWebMapper::toProfile).orElse(null),
                result.confirmedMemories().stream().map(PreferenceWebMapper::toMemory).toList(),
                result.pendingSuggestionCount());
    }

    private static UserPreferencesResponse.Profile toProfile(UserPreferenceProfile profile) {
        StructuredPreferences preferences = profile.preferences();
        return new UserPreferencesResponse.Profile(
                preferences.preferredGenres(),
                preferences.preferredDecades(),
                preferences.preferredMoods(),
                nameOrNull(preferences.energy()),
                nameOrNull(preferences.instrumental()),
                nameOrNull(preferences.explicitContent()),
                profile.updatedAt());
    }

    private static UserPreferencesResponse.Memory toMemory(PreferenceMemory memory) {
        return new UserPreferencesResponse.Memory(
                memory.getId().value().toString(),
                memory.getContent(),
                memory.getOrigin().name(),
                memory.getConfirmationStatus().name(),
                memory.getIndexingStatus().name(),
                memory.getCreatedAt(),
                memory.getUpdatedAt());
    }

    private static String nameOrNull(Enum<?> value) {
        return value == null ? null : value.name();
    }
}
