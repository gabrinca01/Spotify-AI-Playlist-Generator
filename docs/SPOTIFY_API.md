# Spotify Web API Integration Guidelines

This document is the canonical reference for Spotify integration in this project.
All endpoint paths, parameters, and schemas must match the
[OpenAPI specification](https://developer.spotify.com/reference/web-api/open-api-schema.yaml).

## Authorization

| Flow | When to use |
|------|-------------|
| **Authorization Code + PKCE** | Preferred for all user-facing login (enabled by default in Spring Security OAuth2) |
| **Authorization Code** | Acceptable for this app — secure backend holds the Client Secret |
| **Client Credentials** | Only for public, non-user catalog data (not used in v1) |
| **Implicit Grant** | **Never** — deprecated |

### Redirect URIs

Per [Spotify redirect URI requirements](https://developer.spotify.com/documentation/web-api/concepts/redirect_uri):

- **Local dev:** `http://127.0.0.1:{port}/login/oauth2/code/spotify` only — never `http://localhost`
- **Production:** HTTPS only — no wildcards
- Register the exact URI in the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard)

### Scopes (minimum required)

Request only what each feature needs ([scope reference](https://developer.spotify.com/documentation/web-api/concepts/scopes)):

| Scope | Used for | Endpoint |
|-------|----------|----------|
| `playlist-modify-private` | Create/update private playlists | `POST /me/playlists`, `POST/PUT/DELETE /playlists/{id}/items` |
| `playlist-modify-public` | Create/update public playlists | Same as above when `public: true` |
| `playlist-read-private` | Read playlist items for refinement | `GET /playlists/{id}/items` |

**Not requested** (not needed for current features):

- `user-read-email`, `user-read-private` — profile uses `GET /me` (`id`, `display_name` need no extra scope)
- `user-top-read` — personalization not used in v1

## Endpoints Used (from OpenAPI)

| Operation | Method | Path | Notes |
|-----------|--------|------|-------|
| Get Current User's Profile | `GET` | `/me` | OAuth required |
| Search for Item | `GET` | `/search` | `q`, `type=track`, `limit` (max 10), `offset` |
| Create Playlist | `POST` | `/me/playlists` | Body: `name` (required), `description`, `public` |
| Add Items to Playlist | `POST` | `/playlists/{playlist_id}/items` | Body: `uris[]` (max 100) |
| Update Playlist Items | `PUT` | `/playlists/{playlist_id}/items` | Replace all items via `uris` |
| Remove Playlist Items | `DELETE` | `/playlists/{playlist_id}/items` | Body: `items[{uri}]` |
| Get Playlist Items | `GET` | `/playlists/{playlist_id}/items` | For refinement context |
| Refresh Token | `POST` | `https://accounts.spotify.com/api/token` | `grant_type=refresh_token` |

### Deprecated — do not use

| Deprecated | Use instead |
|------------|-------------|
| `POST /playlists/{id}/tracks` | `POST /playlists/{id}/items` |
| `PUT /playlists/{id}/tracks` | `PUT /playlists/{id}/items` |
| `DELETE /playlists/{id}/tracks` | `DELETE /playlists/{id}/items` |
| `POST /users/{user_id}/playlists` | `POST /me/playlists` |

## Token Management

1. **Client Secret** — server-side only (`SPOTIFY_CLIENT_SECRET` env var). Never expose in frontend or logs.
2. **Access token** — encrypt at rest in `users` table; never log.
3. **Refresh** — call token endpoint before expiry ([refreshing tokens](https://developer.spotify.com/documentation/web-api/tutorials/refreshing-tokens)).
4. **Refresh token expired** — return `401` with `REAUTH_REQUIRED`; redirect user through authorization again. Do not retry indefinitely.

Implementation: `SpotifyTokenRefreshService`, `SpotifyOAuthService`.

## Rate Limits

On HTTP **429**:

1. Read `Retry-After` header (seconds)
2. Wait `Retry-After + app.spotify.rate-limit-buffer-ms`
3. Retry with exponential backoff — max `app.spotify.max-retries`
4. **Never** tight-loop or immediate retry

Do **not** rely on Resilience4j fixed-interval retry alone for 429 — use `SpotifyRateLimitInterceptor`.

## Error Handling

Spotify errors return JSON per OpenAPI `ErrorObject`:

```json
{
  "error": {
    "status": 404,
    "message": "Resource not found"
  }
}
```

| HTTP | Action |
|------|--------|
| 400 | `ValidationException` — malformed request |
| 401 | Attempt refresh once; then `UnauthorizedException` / re-auth |
| 403 | `SpotifyIntegrationException` — scope or ownership issue |
| 404 | `ResourceNotFoundException` |
| 429 | Rate limit — wait and retry per above |
| 5xx | Transient — exponential backoff, then fail |

Surface `error.message` to users where safe (never expose tokens).

## Developer Terms of Service

Per [Spotify Developer Terms](https://developer.spotify.com/terms):

- **No prolonged caching** — store only what is needed for the current session/request (playlist IDs, generation history metadata). Do not build a local music catalog.
- **Attribution** — UI must attribute content to Spotify (links to `external_urls.spotify`, "Powered by Spotify" where required).
- **No ML training on Spotify data** — AI prompts use user text only; do not send Spotify track metadata to train models. Structured intent extraction operates on natural language, not Spotify catalog dumps.

## Code Map

| Component | Responsibility |
|-----------|----------------|
| `SpotifyApiPaths` | Canonical path constants from OpenAPI |
| `SpotifyErrorResponse` | `ErrorObject` DTO |
| `SpotifyApiException` | Typed integration errors with Spotify message |
| `SpotifyRateLimitInterceptor` | 429 + `Retry-After` handling |
| `SpotifyTokenRefreshService` | Refresh + re-auth signaling |
| `SpotifyAdapter` | Port implementation orchestrating API calls |
| `SpotifyTrackSearcher` | `GET /search` |
| `SpotifyPlaylistCreator` | `POST /me/playlists` + `POST .../items` |
