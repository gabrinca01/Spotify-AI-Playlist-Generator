package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.dto.command.GeneratePlaylistCommand;
import com.gabriele.spotifyai.application.port.in.GeneratePlaylistUseCase;
import com.gabriele.spotifyai.infrastructure.security.SpotifyOAuthService;
import com.gabriele.spotifyai.infrastructure.web.dto.request.GeneratePlaylistRequest;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for playlist generation.
 *
 * <p>Versioned under /api/v1. Requires Spotify OAuth2 authentication.
 */
@Tag(name = "Playlists", description = "AI-powered playlist generation and refinement")
@FullApplicationOnly
@RestController
@RequestMapping("/api/v1/playlists")
@RequiredArgsConstructor
@SecurityRequirement(name = "oauth2")
public class PlaylistController {

    private final GeneratePlaylistUseCase generatePlaylistUseCase;
    private final SpotifyOAuthService spotifyOAuthService;
    private final WebDtoMapper webDtoMapper;

    /**
     * Generates a new Spotify playlist from a natural language request.
     *
     * @param request the generation request
     * @return the created playlist
     */
    @Operation(summary = "Generate playlist",
            description = "Creates a Spotify playlist from a natural language description")
    @ApiResponse(responseCode = "201", description = "Playlist created successfully")
    @ApiResponse(responseCode = "400", description = "Invalid request")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "502", description = "External service error")
    @PostMapping("/generate")
    public ResponseEntity<PlaylistResponse> generatePlaylist(
            @Valid @RequestBody GeneratePlaylistRequest request) {
        String userId = spotifyOAuthService.getCurrentUserId();
        var command = GeneratePlaylistCommand.builder()
                .userId(userId)
                .prompt(request.prompt())
                .correlationId(CorrelationIdHolder.get())
                .build();
        var result = generatePlaylistUseCase.generate(command);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(webDtoMapper.toResponse(result));
    }
}
