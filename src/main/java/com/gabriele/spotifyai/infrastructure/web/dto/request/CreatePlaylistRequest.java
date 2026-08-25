package com.gabriele.spotifyai.infrastructure.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request to create a Spotify playlist with explicit track search queries.
 */
@Schema(description = "Manual playlist creation request")
public record CreatePlaylistRequest(
        @NotBlank
        @Size(max = 100)
        @Schema(description = "Playlist name", example = "First")
        String name,

        @Size(max = 300)
        @Schema(description = "Optional playlist description")
        String description,

        @NotEmpty
        @Size(max = 50)
        @Schema(description = "Spotify search queries, one per track", example = "[\"Bad Michael Jackson\"]")
        List<@NotBlank @Size(max = 200) String> trackQueries) {
}
