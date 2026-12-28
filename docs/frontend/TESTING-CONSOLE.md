# Personal Testing Console

This frontend is an internal testing console for the Spotify AI Playlist Generator. It is not a public product UI.

## What it does

- **Playlist Generator** — submit a natural-language prompt, inspect the created playlist, extracted intent, and Spotify search diagnostics.
- **My Preferences** — load and edit the structured profile, inspect confirmed memories and indexing status, confirm or reject pending suggestions, reindex a memory, and delete all preferences.
- **Preference Testing** — run `POST /api/v1/users/me/preferences/memories/search` and inspect the returned memories and cosine distances.

Stored preferences are **not** used during playlist generation. The console labels that limitation on the generator screen.

## Run locally

1. Start PostgreSQL and the Spring Boot backend on `http://127.0.0.1:8080`.
2. Build the UI into the backend static resources:

```bash
cd frontend
npm install
npm test
npm run build
```

3. Open `http://127.0.0.1:8080` and sign in with Spotify.

Use `127.0.0.1`, not `localhost`. The Spotify redirect URI is registered for `http://127.0.0.1:8080/login/oauth2/code/spotify`.

### Optional Vite dev server

```bash
cd frontend
npm run dev
```

The Vite server listens on `http://127.0.0.1:5173` and proxies `/api`, `/oauth2`, `/login`, and `/logout` to the backend. Spotify still returns to the backend origin after login. After a successful login you can continue on `http://127.0.0.1:5173` because the session cookie is scoped to the host, not the port.

If the UI is served from a different origin than the API, set:

| Variable | Purpose |
|----------|---------|
| `VITE_API_BASE_URL` | Backend origin. Leave empty for same-origin or the Vite proxy. |
| `CORS_ALLOWED_ORIGINS` | Exact frontend origins allowed by the backend. Wildcards are rejected. |

## Authentication

The console uses the existing Spotify OAuth2 session. It does not store Spotify access tokens in `localStorage`, logs, or the UI.

- Unauthenticated API calls return `401`.
- State-changing requests fetch `GET /api/v1/csrf` and send the token in `X-XSRF-TOKEN`.
- Logout is `POST /logout` with the CSRF header.

## Implemented API integrations

| Action | Endpoint |
|--------|----------|
| Current user | `GET /api/v1/users/me` |
| CSRF token | `GET /api/v1/csrf` |
| Generate playlist | `POST /api/v1/playlists/generate` |
| Read preferences | `GET /api/v1/users/me/preferences` |
| Save structured profile | `PUT /api/v1/users/me/preferences/profile` |
| Delete preferences | `DELETE /api/v1/users/me/preferences` |
| Submit feedback | `POST /api/v1/users/me/preferences/feedback` |
| List suggestions | `GET /api/v1/users/me/preferences/suggestions` |
| Confirm suggestion | `POST /api/v1/users/me/preferences/suggestions/{id}/confirm` |
| Reject suggestion | `POST /api/v1/users/me/preferences/suggestions/{id}/reject` |
| Reindex memory | `POST /api/v1/users/me/preferences/memories/{id}/reindex` |
| Search memories | `POST /api/v1/users/me/preferences/memories/search` |
| Login | `GET /oauth2/authorization/spotify` |
| Logout | `POST /logout` |

## Backend additions used by the console

These are additive and do not change existing fields:

- Playlist generation responses include `extractedIntent`, a snapshot of the schema-v2 `PlaylistIntent`.
- Preference memories include `indexingStatus` and `updatedAt`.

## Backend limitations that affect the UI

- Clarification is returned as a `400` validation error: `Validation failed for 'clarification': ...`. There is no conversational continuation endpoint. The UI shows the question and lets you edit the prompt.
- The search API returns ranked memories or an empty list. It does not return `FOUND` / `NO_RELEVANT_PREFERENCES`. The UI derives those labels from a `200` body. `503` with `RETRIEVAL_UNAVAILABLE` is shown as retrieval unavailable.
- Search results include cosine distance only. The API does not return a relevance explanation.
- Track summaries include a Spotify track URI, not a track URL. The UI builds `https://open.spotify.com/track/{id}` from that URI.
- Playlist descriptions are not on `PlaylistResponse`. Description is shown only if `extractedIntent.description` is present.
- There is no API field for “constraints that were actually verified”.
- General feedback comments are accepted and discarded. Only `rememberThis` becomes a pending suggestion.
- Preferences are not connected to `GeneratePlaylistService`.

## Manual test scenarios

1. Generate “Create a playlist with 90s alternative rock.” Inspect title, tracks, intent genres, and year range.
2. Generate “Create exactly 25 songs, including at least 3 Radiohead tracks.” Check exact-count handling and required-artist coverage from the returned tracks.
3. Generate “Create something like my favorite band.” Confirm the clarification question appears, then add the missing band name to the prompt and generate again.
4. Save structured preferences, add a free-text memory, and watch indexing status.
5. Submit feedback with `rememberThis`, confirm the pending suggestion, and confirm it appears as a memory only after confirmation.
6. Reject a suggestion and confirm it does not become a memory.
7. On Preference Testing, search “Suggest something similar to Radiohead.” Inspect returned memories and distances. An HTTP 200 is not a quality pass.
8. Disable retrieval and confirm the UI shows retrieval unavailable.

Session history is stored in `sessionStorage` for the current browser tab only.
