package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.dto.query.GetUserHistoryQuery;
import com.gabriele.spotifyai.application.port.in.GetUserHistoryUseCase;
import com.gabriele.spotifyai.infrastructure.security.SpotifyOAuthService;
import com.gabriele.spotifyai.infrastructure.web.dto.response.HistoryEntryResponse;
import com.gabriele.spotifyai.infrastructure.web.mapper.WebDtoMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for user generation history.
 */
@Tag(name = "History", description = "User playlist generation history")
@FullApplicationOnly
@RestController
@RequestMapping("/api/v1/history")
@RequiredArgsConstructor
@SecurityRequirement(name = "oauth2")
public class HistoryController {

    private final GetUserHistoryUseCase getUserHistoryUseCase;
    private final SpotifyOAuthService spotifyOAuthService;
    private final WebDtoMapper webDtoMapper;

    /**
     * Retrieves paginated generation history for the authenticated user.
     *
     * @param page zero-based page number
     * @param size page size (max 100)
     * @return list of history entries
     */
    @Operation(summary = "Get generation history",
            description = "Returns paginated playlist generation history for the current user")
    @GetMapping
    public ResponseEntity<List<HistoryEntryResponse>> getHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String userId = spotifyOAuthService.getCurrentUserId();
        var query = GetUserHistoryQuery.builder()
                .userId(userId)
                .page(page)
                .size(size)
                .build();
        var results = getUserHistoryUseCase.getHistory(query);
        return ResponseEntity.ok(webDtoMapper.toHistoryResponses(results));
    }
}
