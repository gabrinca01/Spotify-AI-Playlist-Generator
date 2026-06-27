package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Response DTO for {@code GET /me} per Spotify OpenAPI {@code PrivateUserObject}.
 *
 * @see <a href="https://developer.spotify.com/reference/web-api/open-api-schema.yaml">OpenAPI schema</a>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpotifyUserProfileResponse(
        String id,
        @JsonProperty("display_name") String displayName,
        String email,
        String country,
        List<SpotifyImageObject> images) {

    /**
     * Spotify image object from the user profile.
     *
     * @param url    image URL
     * @param height image height in pixels
     * @param width  image width in pixels
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifyImageObject(String url, Integer height, Integer width) {}
}
