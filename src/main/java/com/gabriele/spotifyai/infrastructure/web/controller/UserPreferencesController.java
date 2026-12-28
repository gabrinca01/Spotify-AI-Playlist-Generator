package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.port.in.ManagePreferenceSuggestionsUseCase;
import com.gabriele.spotifyai.application.port.in.ManagePreferencesUseCase;
import com.gabriele.spotifyai.application.port.in.ReindexPreferenceMemoryUseCase;
import com.gabriele.spotifyai.application.port.in.SearchPreferenceMemoriesUseCase;
import com.gabriele.spotifyai.application.port.in.SubmitPreferenceFeedbackUseCase;
import com.gabriele.spotifyai.domain.preference.PreferenceMemoryId;
import com.gabriele.spotifyai.infrastructure.web.dto.request.SavePreferenceProfileRequest;
import com.gabriele.spotifyai.infrastructure.web.dto.request.SearchPreferenceMemoriesRequest;
import com.gabriele.spotifyai.infrastructure.web.dto.request.SubmitPreferenceFeedbackRequest;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PreferenceFeedbackResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PreferenceMemorySearchResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PreferenceSuggestionResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.UserPreferencesResponse;
import com.gabriele.spotifyai.infrastructure.web.mapper.PreferenceWebMapper;
import com.gabriele.spotifyai.shared.exception.ValidationException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for the authenticated user's own music preferences. Paths use
 * {@code /me}; there is no endpoint that addresses another user's preferences.
 */
@Tag(name = "Preferences", description = "User-declared music preferences")
@RestController
@RequestMapping("/api/v1/users/me/preferences")
@RequiredArgsConstructor
@SecurityRequirement(name = "oauth2")
public class UserPreferencesController {

    private final ManagePreferencesUseCase managePreferencesUseCase;
    private final SubmitPreferenceFeedbackUseCase submitPreferenceFeedbackUseCase;
    private final ManagePreferenceSuggestionsUseCase managePreferenceSuggestionsUseCase;
    private final ReindexPreferenceMemoryUseCase reindexPreferenceMemoryUseCase;
    private final SearchPreferenceMemoriesUseCase searchPreferenceMemoriesUseCase;
    private final PreferenceWebMapper preferenceWebMapper;

    @Operation(summary = "Get my preferences",
            description = "Returns the structured profile and confirmed free-text preferences")
    @ApiResponse(responseCode = "200", description = "Preferences retrieved")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @GetMapping
    public ResponseEntity<UserPreferencesResponse> getPreferences() {
        return ResponseEntity.ok(preferenceWebMapper.toResponse(managePreferencesUseCase.getPreferences()));
    }

    @Operation(summary = "Save my preferences (onboarding)",
            description = "Replaces structured preferences; free text is stored as confirmed preferences")
    @ApiResponse(responseCode = "200", description = "Preferences saved")
    @ApiResponse(responseCode = "400", description = "Invalid preferences")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @PutMapping("/profile")
    public ResponseEntity<UserPreferencesResponse> saveProfile(
            @Valid @RequestBody SavePreferenceProfileRequest request) {
        var result = managePreferencesUseCase.saveProfile(preferenceWebMapper.toCommand(request));
        return ResponseEntity.ok(preferenceWebMapper.toResponse(result));
    }

    @Operation(summary = "Delete all my preferences",
            description = "Deletes the structured profile and every stored preference")
    @ApiResponse(responseCode = "204", description = "Preferences deleted (also when none existed)")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @DeleteMapping
    public ResponseEntity<Void> deleteAllPreferences() {
        managePreferencesUseCase.deleteAllPreferences();
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Submit feedback",
            description = "Counts satisfaction. rememberThis becomes a pending suggestion. The comment is discarded.")
    @ApiResponse(responseCode = "200", description = "Feedback recorded")
    @ApiResponse(responseCode = "400", description = "Invalid feedback")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "403", description = "Missing or invalid CSRF token")
    @PostMapping("/feedback")
    public ResponseEntity<PreferenceFeedbackResponse> submitFeedback(
            @Valid @RequestBody SubmitPreferenceFeedbackRequest request) {
        var result = submitPreferenceFeedbackUseCase.submit(preferenceWebMapper.toFeedbackCommand(request));
        return ResponseEntity.ok(preferenceWebMapper.toFeedbackResponse(result));
    }

    @Operation(summary = "List my pending preference suggestions")
    @ApiResponse(responseCode = "200", description = "Pending suggestions, oldest first")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @GetMapping("/suggestions")
    public ResponseEntity<List<PreferenceSuggestionResponse>> listSuggestions() {
        var suggestions = managePreferenceSuggestionsUseCase.listPending().stream()
                .map(preferenceWebMapper::toSuggestion)
                .toList();
        return ResponseEntity.ok(suggestions);
    }

    @Operation(summary = "Confirm a pending suggestion",
            description = "Confirms the suggestion for the authenticated user. Does not generate an embedding.")
    @ApiResponse(responseCode = "200", description = "Suggestion confirmed, or it was already confirmed")
    @ApiResponse(responseCode = "400", description = "Invalid id, or the confirmed-memory limit was reached")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "403", description = "Missing or invalid CSRF token")
    @ApiResponse(responseCode = "404", description = "No such suggestion for the authenticated user")
    @ApiResponse(responseCode = "409", description = "The suggestion is not pending")
    @PostMapping("/suggestions/{id}/confirm")
    public ResponseEntity<PreferenceSuggestionResponse> confirmSuggestion(@PathVariable String id) {
        var memory = managePreferenceSuggestionsUseCase.confirm(parseId(id));
        return ResponseEntity.ok(preferenceWebMapper.toSuggestion(memory));
    }

    @Operation(summary = "Reject a pending suggestion")
    @ApiResponse(responseCode = "204", description = "Suggestion rejected, or it was already rejected")
    @ApiResponse(responseCode = "400", description = "Invalid id")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "403", description = "Missing or invalid CSRF token")
    @ApiResponse(responseCode = "404", description = "No such suggestion for the authenticated user")
    @ApiResponse(responseCode = "409", description = "The suggestion is not pending")
    @PostMapping("/suggestions/{id}/reject")
    public ResponseEntity<Void> rejectSuggestion(@PathVariable String id) {
        managePreferenceSuggestionsUseCase.reject(parseId(id));
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Queue a confirmed preference for reindexing",
            description = "Marks the memory pending for the background worker. Does not generate an embedding.")
    @ApiResponse(responseCode = "202", description = "Queued, or the memory was already pending")
    @ApiResponse(responseCode = "400", description = "Invalid id")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "403", description = "Missing or invalid CSRF token")
    @ApiResponse(responseCode = "404", description = "No such preference for the authenticated user")
    @ApiResponse(responseCode = "409", description = "Not confirmed, or indexing is already in progress")
    @ApiResponse(responseCode = "503", description = "Indexing worker is not enabled")
    @PostMapping("/memories/{id}/reindex")
    public ResponseEntity<Void> reindex(@PathVariable String id) {
        reindexPreferenceMemoryUseCase.request(parseId(id));
        return ResponseEntity.accepted().build();
    }

    @Operation(summary = "Search my confirmed preference memories",
            description = "Embeds the query transiently and returns the closest confirmed, indexed memories as data. Does not create a memory or call the playlist planner.")
    @ApiResponse(responseCode = "200", description = "Ranked memories, possibly empty")
    @ApiResponse(responseCode = "400", description = "Invalid query or limit")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "403", description = "Missing or invalid CSRF token")
    @ApiResponse(responseCode = "503", description = "Preference retrieval is not enabled")
    @PostMapping("/memories/search")
    public ResponseEntity<PreferenceMemorySearchResponse> search(
            @Valid @RequestBody SearchPreferenceMemoriesRequest request) {
        var matches = searchPreferenceMemoriesUseCase.search(request.query(), request.limit());
        return ResponseEntity.ok(preferenceWebMapper.toSearchResponse(matches));
    }

    private static PreferenceMemoryId parseId(String id) {
        try {
            return PreferenceMemoryId.of(id);
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("id", "must be a UUID");
        }
    }
}
