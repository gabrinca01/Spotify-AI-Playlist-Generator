package com.gabriele.spotifyai.infrastructure.adapter.spotify;

/**
 * Canonical Spotify Web API paths from the
 * <a href="https://developer.spotify.com/reference/web-api/open-api-schema.yaml">OpenAPI schema</a>.
 *
 * <p>All adapters must reference these constants — do not hardcode or guess paths.
 */
public final class SpotifyApiPaths {

    private SpotifyApiPaths() {}

    /** Token endpoint (not under /v1). */
    public static final String TOKEN_URI = "https://accounts.spotify.com/api/token";

    /** Authorization endpoint. */
    public static final String AUTHORIZE_URI = "https://accounts.spotify.com/authorize";

    /** {@code GET} — Get Current User's Profile. */
    public static final String CURRENT_USER = "/me";

    /**
     * {@code GET} — Search for Item.
     * Query params: {@code q}, {@code type}, {@code limit} (max 10), {@code offset}.
     */
    public static final String SEARCH = "/search";

    /** {@code POST} — Create Playlist for the current user. */
    public static final String CREATE_PLAYLIST = "/me/playlists";

    /** {@code GET} — Get Current User's Playlists. */
    public static final String CURRENT_USER_PLAYLISTS = "/me/playlists";

    /**
     * {@code GET/POST/PUT/DELETE} — Playlist items (preferred over deprecated {@code /tracks}).
     *
     * @param playlistId Spotify playlist ID
     */
    public static String playlistItems(String playlistId) {
        return "/playlists/" + playlistId + "/items";
    }

    /**
     * {@code GET/PUT} — Update playlist metadata.
     *
     * @param playlistId Spotify playlist ID
     */
    public static String playlist(String playlistId) {
        return "/playlists/" + playlistId;
    }
}
