package com.gabriele.spotifyai.infrastructure.web.controller;

import com.gabriele.spotifyai.application.dto.command.AddTracksToPlaylistCommand;
import com.gabriele.spotifyai.application.dto.command.CreatePlaylistCommand;
import com.gabriele.spotifyai.application.port.in.AddTracksToPlaylistUseCase;
import com.gabriele.spotifyai.application.port.in.CreatePlaylistUseCase;
import com.gabriele.spotifyai.application.port.in.ListUserPlaylistsUseCase;
import com.gabriele.spotifyai.infrastructure.web.dto.request.AddTracksToPlaylistRequest;
import com.gabriele.spotifyai.infrastructure.web.dto.request.CreatePlaylistRequest;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PlaylistResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.UserPlaylistResponse;
import com.gabriele.spotifyai.infrastructure.web.mapper.WebDtoMapper;
import com.gabriele.spotifyai.shared.config.FullApplicationOnly;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for manual playlist creation and track addition.
 */
@Tag(name = "Playlists", description = "Spotify playlist creation")
@FullApplicationOnly
@RestController
@RequestMapping("/api/v1/playlists")
@RequiredArgsConstructor
@SecurityRequirement(name = "oauth2")
public class CreatePlaylistController {

    private final CreatePlaylistUseCase createPlaylistUseCase;
    private final AddTracksToPlaylistUseCase addTracksToPlaylistUseCase;
    private final ListUserPlaylistsUseCase listUserPlaylistsUseCase;
    private final WebDtoMapper webDtoMapper;

    /**
     * Lists playlists owned by the authenticated Spotify user.
     */
    @Operation(summary = "List my playlists",
            description = "Returns Spotify playlists for the logged-in user")
    @ApiResponse(responseCode = "200", description = "Playlists returned")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @GetMapping
    public ResponseEntity<List<UserPlaylistResponse>> listPlaylists() {
        return ResponseEntity.ok(
                webDtoMapper.toUserPlaylistResponses(listUserPlaylistsUseCase.listCurrentUserPlaylists()));
    }

    /**
     * Creates a Spotify playlist from a name and track search queries.
     */
    @Operation(summary = "Create playlist",
            description = "Creates a Spotify playlist and adds tracks found via search queries")
    @ApiResponse(responseCode = "201", description = "Playlist created successfully")
    @ApiResponse(responseCode = "400", description = "Invalid request or track not found")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "502", description = "Spotify API error")
    @PostMapping
    public ResponseEntity<PlaylistResponse> createPlaylist(
            @Valid @RequestBody CreatePlaylistRequest request) {
        var command = CreatePlaylistCommand.builder()
                .name(request.name())
                .description(request.description())
                .trackQueries(request.trackQueries())
                .build();
        var result = createPlaylistUseCase.create(command);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(webDtoMapper.toResponse(result));
    }

    /**
     * Appends searched tracks to an existing Spotify playlist.
     */
    @Operation(summary = "Add tracks to playlist",
            description = "Searches Spotify for each query and appends the top match to the playlist")
    @ApiResponse(responseCode = "200", description = "Tracks added successfully")
    @ApiResponse(responseCode = "400", description = "Invalid request or track not found")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "502", description = "Spotify API error")
    @PostMapping("/{playlistId}/tracks")
    public ResponseEntity<PlaylistResponse> addTracks(
            @PathVariable String playlistId,
            @Valid @RequestBody AddTracksToPlaylistRequest request) {
        var command = AddTracksToPlaylistCommand.builder()
                .playlistId(playlistId)
                .trackQueries(request.trackQueries())
                .build();
        var result = addTracksToPlaylistUseCase.addTracks(command);
        return ResponseEntity.ok(webDtoMapper.toResponse(result));
    }
}
