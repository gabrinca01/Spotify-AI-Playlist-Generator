package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.dto.command.RefinePlaylistCommand;
import com.gabriele.spotifyai.application.port.in.RefinePlaylistUseCase;
import com.gabriele.spotifyai.infrastructure.security.SpotifyOAuthService;
import com.gabriele.spotifyai.infrastructure.web.dto.request.RefinePlaylistRequest;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PlaylistResponse;
import com.gabriele.spotifyai.infrastructure.web.mapper.WebDtoMapper;
import com.gabriele.spotifyai.shared.logging.CorrelationIdHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for conversational playlist refinement.
 */
@Tag(name = "Playlists", description = "AI-powered playlist generation and refinement")
@FullApplicationOnly
@RestController
@RequestMapping("/api/v1/playlists")
@RequiredArgsConstructor
@SecurityRequirement(name = "oauth2")
public class PlaylistRefinementController {

    private final RefinePlaylistUseCase refinePlaylistUseCase;
    private final SpotifyOAuthService spotifyOAuthService;
    private final WebDtoMapper webDtoMapper;

    /**
     * Refines an existing playlist via conversational prompt.
     *
     * @param playlistId the Spotify playlist ID
     * @param request    the refinement request
     * @return the updated playlist
     */
    @Operation(summary = "Refine playlist",
            description = "Modifies an existing playlist based on a follow-up prompt")
    @ApiResponse(responseCode = "200", description = "Playlist refined successfully")
    @ApiResponse(responseCode = "404", description = "Playlist not found")
    @PostMapping("/{playlistId}/refine")
    public ResponseEntity<PlaylistResponse> refinePlaylist(
            @PathVariable String playlistId,
            @Valid @RequestBody RefinePlaylistRequest request) {
        String userId = spotifyOAuthService.getCurrentUserId();
        var command = RefinePlaylistCommand.builder()
                .userId(userId)
                .playlistId(playlistId)
                .prompt(request.prompt())
                .correlationId(CorrelationIdHolder.get())
                .build();
        var result = refinePlaylistUseCase.refine(command);
        return ResponseEntity.ok(webDtoMapper.toResponse(result));
    }
}
