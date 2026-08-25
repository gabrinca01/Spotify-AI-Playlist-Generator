package com.gabriele.spotifyai.infrastructure.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request to append tracks to an existing Spotify playlist.
 */
@Schema(description = "Add tracks to playlist request")
public record AddTracksToPlaylistRequest(
        @NotEmpty
        @Size(max = 50)
        @Schema(description = "Spotify search queries, one per track", example = "[\"Billie Jean Michael Jackson\"]")
        List<@NotBlank @Size(max = 200) String> trackQueries) {
}
