# 11 — SpotifyClientPort vs SpotifyCredentialsPort

**Prerequisites:** [01-hexagonal-architecture.md](01-hexagonal-architecture.md), [12-oauth-and-security-boundary.md](12-oauth-and-security-boundary.md).

---

## Two different jobs

| Job | Questions it answers |
|-----|----------------------|
| **Catalog / playlist HTTP** | Search tracks? Create playlist? Add items? Get playlist? |
| **User session credentials** | Is this user’s access token expired? Refresh it? Persist new tokens? |

Mixing them into one “SpotifyService” that both refreshes tokens and searches creates a blurry API where tool code might accidentally grow “pass me a refresh token” parameters.

---

## What we chose

### SpotifyClientPort

Outbound port for **Spotify Web API operations** used by tools and use cases.

Implemented by `SpotifyAdapter` (delegates to helpers like `SpotifyTrackSearcher`, playlist creator, etc.).

### SpotifyCredentialsPort

Outbound port for **ensureValidToken(User)** (and related credential lifecycle).

Implemented in the security area (e.g. `SpotifyOAuthService`).

### Flow in GeneratePlaylistService

```text
load User
  → credentialsPort.ensureValidToken(user)  // session work
  → pass OAuthToken into planner context / createPlaylist calls
  → clientPort.search / create / add         // API work
```

Tools receive the token via `AiToolExecutionContext`, not via LLM args.

---

## What we rejected

### Separate `SpotifyPlaylistPort` only for create

Unnecessary split: create is already a method on `SpotifyClientPort`. Ports should follow **reasons to change**, not every noun.

### Folding credentials into `SpotifyClientPort`

Then every search signature risks growing auth concerns; testing catalog logic requires mocking refresh; mental model “HTTP API” vs “login session” collapses.

---

## Interview answer

> “Catalog operations and token lifecycle have different reasons to change. SpotifyClientPort is the Web API. SpotifyCredentialsPort refreshes and persists tokens for a User. The use case loads a valid token once and places it on the tool context.”

---

## Where to look

- `application/port/out/SpotifyClientPort.java`
- `application/port/out/SpotifyCredentialsPort.java`
- `infrastructure/adapter/spotify/SpotifyAdapter.java`
- `docs/ARCHITECTURE.md` mermaid for GPS → Cred / Client
