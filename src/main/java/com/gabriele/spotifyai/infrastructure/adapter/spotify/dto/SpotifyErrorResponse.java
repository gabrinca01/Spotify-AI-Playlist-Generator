package com.gabriele.spotifyai.infrastructure.adapter.spotify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Spotify API error envelope from OpenAPI {@code ErrorObject}.
 *
 * <pre>{@code
 * {
 *   "error": {
 *     "status": 404,
 *     "message": "Resource not found"
 *   }
 * }
 * }</pre>
 *
 * @param error the error details
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SpotifyErrorResponse(SpotifyErrorObject error) {

    /**
     * OpenAPI ErrorObject: {@code status} + {@code message}.
     *
     * @param status  HTTP status (400–599)
     * @param message short description of the cause
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SpotifyErrorObject(int status, String message) {}
}
