package com.gabriele.spotifyai.application.dto.command;

import lombok.Builder;

import java.util.List;

/**
 * Command to create a Spotify playlist with explicit track search queries.
 */
@Builder
public record CreatePlaylistCommand(
        String name,
        String description,
        List<String> trackQueries) {
}
