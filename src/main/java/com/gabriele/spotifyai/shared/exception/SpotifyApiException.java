package com.gabriele.spotifyai.shared.exception;

import lombok.Getter;

/**
 * Spotify Web API error with the documented {@code ErrorObject} fields.
 *
 * <p>Use {@link #getSpotifyMessage()} for user-facing feedback.
 * Never include tokens or raw response bodies in the message.
 */
@Getter
public class SpotifyApiException extends SpotifyIntegrationException {

    private final int httpStatus;
    private final String spotifyMessage;
    private final boolean reauthRequired;

    public SpotifyApiException(int httpStatus, String spotifyMessage) {
        super(mapToErrorCode(httpStatus), formatMessage(httpStatus, spotifyMessage));
        this.httpStatus = httpStatus;
        this.spotifyMessage = spotifyMessage;
        this.reauthRequired = httpStatus == 401;
    }

    public SpotifyApiException(int httpStatus, String spotifyMessage, Throwable cause) {
        super(mapToErrorCode(httpStatus), formatMessage(httpStatus, spotifyMessage), cause);
        this.httpStatus = httpStatus;
        this.spotifyMessage = spotifyMessage;
        this.reauthRequired = httpStatus == 401;
    }

    /**
     * Creates an exception signaling that the user must re-authorize (refresh token invalid).
     */
    public static SpotifyApiException reauthRequired(String spotifyMessage) {
        SpotifyApiException ex = new SpotifyApiException(401, spotifyMessage);
        return ex;
    }

    private static String mapToErrorCode(int status) {
        return switch (status) {
            case 400 -> "SPOTIFY_BAD_REQUEST";
            case 401 -> "SPOTIFY_UNAUTHORIZED";
            case 403 -> "SPOTIFY_FORBIDDEN";
            case 404 -> "SPOTIFY_NOT_FOUND";
            case 429 -> "SPOTIFY_RATE_LIMITED";
            default -> status >= 500 ? "SPOTIFY_SERVER_ERROR" : "SPOTIFY_INTEGRATION_ERROR";
        };
    }

    private static String formatMessage(int status, String spotifyMessage) {
        if (spotifyMessage == null || spotifyMessage.isBlank()) {
            return "Spotify API request failed with status " + status;
        }
        return spotifyMessage;
    }
}
