package com.gabriele.spotifyai.shared.exception;

/**
 * Thrown when Spotify API integration fails.
 *
 * <p>Wraps HTTP errors, rate limits, and token issues from Spotify.
 */
public class SpotifyIntegrationException extends BusinessException {

    public SpotifyIntegrationException(String message) {
        super("SPOTIFY_INTEGRATION_ERROR", message);
    }

    public SpotifyIntegrationException(String errorCode, String message) {
        super(errorCode, message);
    }

    public SpotifyIntegrationException(String message, Throwable cause) {
        super("SPOTIFY_INTEGRATION_ERROR", message, cause);
    }

    public SpotifyIntegrationException(String errorCode, String message, Throwable cause) {
        super(errorCode, message, cause);
    }
}
