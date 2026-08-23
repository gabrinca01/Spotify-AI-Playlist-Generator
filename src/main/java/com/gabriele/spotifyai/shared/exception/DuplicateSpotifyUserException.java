package com.gabriele.spotifyai.shared.exception;

/**
 * Raised when a Spotify user already exists and cannot be created again.
 */
public class DuplicateSpotifyUserException extends BusinessException {

    public DuplicateSpotifyUserException(String spotifyUserId) {
        super("DUPLICATE_SPOTIFY_USER", "User already registered for Spotify ID: " + spotifyUserId);
    }
}
