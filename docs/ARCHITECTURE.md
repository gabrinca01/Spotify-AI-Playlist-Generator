# Architecture

> **Learning path:** If terms like *domain*, *port*, *adapter*, or *ArchUnit* are unfamiliar, read [concepts/README.md](concepts/README.md) and [concepts/00-GLOSSARY.md](concepts/00-GLOSSARY.md) first. This document assumes that vocabulary.
>
> **AI evaluation (intent extraction):** see [evaluation/README.md](evaluation/README.md).

## Overview

Spotify AI Playlist Generator follows **Hexagonal Architecture** (Ports & Adapters) combined with **Domain-Driven Design**. The codebase is organized into four top-level packages under `com.gabriele.spotifyai`:

```
com.gabriele.spotifyai
├── domain/                  # Pure business logic — zero framework dependencies
├── application/             # Use case orchestration — depends on domain + port interfaces
├── infrastructure/          # Adapters, config, frameworks — depends on application ports
└── shared/                # Cross-cutting utilities (exceptions, logging)
```

## Layer Responsibilities

### Domain Layer (`domain/`)

The heart of the application. Contains rich domain models, value objects, domain services, and domain events.

| Package | Responsibility |
|---------|---------------|
| `domain.user` | User aggregate, OAuthToken value object |
| `domain.playlist` | Playlist aggregate, Track, PlaylistIntent |
| `domain.generation` | Generation request lifecycle, history read model |
| `domain.event` | Domain events (PlaylistCreated, PlaylistRefined) |
| `domain.service` | Domain services (PlaylistCompositionService) |
| `domain.audit` | AuditEntry value object |
| `domain.shared` | Shared value objects (DomainId, YearRange, DurationConstraint) |

**Rules:**
- No Spring annotations
- No JPA annotations
- No imports from infrastructure or application layers
- Business invariants enforced in aggregate methods

### Application Layer (`application/`)

Orchestrates use cases by coordinating domain objects and outbound ports. Contains no business rules — those live in domain.

| Package | Responsibility |
|---------|---------------|
| `application.port.in` | Inbound port interfaces (use case contracts) |
| `application.port.out` | Outbound port interfaces (external system contracts) |
| `application.service` | Use case implementations |
| `application.tool` | Allow-listed AI tools and dispatcher (no Spotify HTTP) |
| `application.dto` | Command, query, and result DTOs |

**Rules:**
- Depends on domain layer and port interfaces only
- No framework-specific code (except `@Service`, `@Transactional`)
- Use cases are the single entry point for business operations

### Infrastructure Layer (`infrastructure/`)

Implements outbound ports and exposes inbound ports via HTTP adapters. All framework code lives here.

| Package | Responsibility |
|---------|---------------|
| `infrastructure.adapter.ai` | OpenAI integration (PromptTemplateProvider, AiIntentExtractor, SpringAiPlannerAdapter) |
| `infrastructure.adapter.spotify` | Spotify Web API (search, create, OAuth refresh) |
| `infrastructure.adapter.persistence` | JPA entities, repositories, mappers |
| `infrastructure.adapter.event` | Domain event publishing, audit persistence |
| `infrastructure.web` | REST controllers, request/response DTOs, exception handler |
| `infrastructure.security` | OAuth2 config, token management |
| `infrastructure.config` | Spring configuration, properties classes |
| `infrastructure.logging` | Correlation ID filter, MDC setup |
| `infrastructure.monitoring` | Metrics, health indicators |

**Rules:**
- Implements application port interfaces
- Maps between domain models and infrastructure representations
- Framework leakage stops here — never reaches domain

### Shared Layer (`shared/`)

Cross-cutting concerns used by multiple layers but containing no business logic.

| Package | Responsibility |
|---------|---------------|
| `shared.exception` | Exception hierarchy, ErrorResponse |
| `shared.logging` | CorrelationIdHolder (thread-local) |

## Dependency Direction

```
Infrastructure → Application → Domain
     ↓                ↓
  Adapters         Ports (interfaces)
  (implements)     (defined by application)
```

**The Dependency Inversion Principle is central:**
- Application layer defines port interfaces (what it needs)
- Infrastructure layer implements those interfaces (how it's done)
- Domain layer knows nothing about either

Application services must not import infrastructure adapter or security classes. `GeneratePlaylistService` talks to `SpotifyClientPort` and `SpotifyCredentialsPort` only.

```mermaid
flowchart BT
    domain[domain]
    application[application]
    infrastructure[infrastructure]

    application --> domain
    infrastructure --> application
    infrastructure --> domain
```

```mermaid
flowchart LR
    GPS[GeneratePlaylistService]
    Cred[SpotifyCredentialsPort]
    Client[SpotifyClientPort]
    OAuth[SpotifyOAuthService]
    Adapter[SpotifyAdapter]
    Creator[SpotifyPlaylistCreator]

    GPS --> Cred
    GPS --> Client
    OAuth -.->|implements| Cred
    Adapter -.->|implements| Client
    Adapter --> Creator
```

Playlist **creation** is already `SpotifyClientPort.createPlaylist` — no separate `SpotifyPlaylistPort`. Token refresh/persistence is `SpotifyCredentialsPort` because that is user-session work, not catalog HTTP.

## Request Flow: Generate Playlist

```
POST /api/v1/playlists/generate
        │
        ▼
PlaylistController (infrastructure/web)
        │ maps HTTP DTO → GeneratePlaylistCommand
        ▼
GeneratePlaylistService (application/service)
        │
        ├── UserRepositoryPort.findById()
        ├── SpotifyCredentialsPort.ensureValidToken()
        ├── AiClientPort.extractIntent()           // PlaylistIntent (high-level request)
        ├── PlaylistCompositionService.validateIntentFeasibility()
        ├── PlaylistIntentSearchMapper.plan()      // Java-owned SearchPlan
        ├── MandatorySearchService.execute()       // mandatory searches, then bounded expansion
        │         └── SpotifyClientPort.searchTracks()
        ├── PlaylistCompositionService.applyHardFilters()
        ├── AiCandidateSelectionPort.proposeSelection()
        ├── CandidateSelectionValidator + required-coverage checks
        └── SpotifyClientPort.createPlaylist()     // Java creates and populates
        │
        ▼
PlaylistResponse ← mapped from PlaylistGenerationResult
```

## AI Tool Calling Architecture

Tool calling was introduced so the LLM can choose **which catalog capability** to use, while Java remains in charge of **whether** the call is allowed and **how** it is performed against Spotify.

### PlaylistIntent decision

`PlaylistIntent` stays as **(A) the initial high-level representation of the user's request** (title, artists, genres, years, maxTracks).

It is **not** replaced by tool arguments. A separate `TrackSearchCriteria` describes **one** catalog lookup. That avoids duplicating `AiPlaylistIntent` / `SearchIntent` / `ToolIntent`.

| Type | Responsibility |
|------|----------------|
| `PlaylistIntent` | What the user asked for as a playlist |
| `TrackSearchToolRequest` | Untrusted LLM arguments for one search |
| `TrackSearchCriteria` | Validated semantic search (domain) |
| `AiTool` / `AiToolDispatcher` | Allow-list + validation + execution |
| `CreatePlaylistToolRequest` | Untrusted LLM arguments for playlist create |
| `AddTracksToolRequest` | Untrusted LLM arguments for adding tracks |

Java still validates, authenticates, dispatches, and calls Spotify. The model is advisory.

### Why the LLM does not construct raw Spotify URLs

Spotify `GET /search` uses a query string (`q=artist:"…" year:1990-1999`). If the model built that URL (or any `https://api.spotify.com/v1/...` path), it could:

* hit unsupported endpoints
* skip pagination / `limit` caps (max 10 per request)
* ignore artist-id matching and rate-limit handling

Semantic fields (`artist`, `genre`, `yearFrom`, `yearTo`, `limit`) are translated **only** in `SpotifyTrackSearcher`.

### Why the backend remains in control

```
LLM chooses WHAT   →  search / create / add (named tools only)
Application WHETHER →  unknown tools rejected; args validated; token from security context
Adapter HOW         →  Spotify field filters, pagination, playlist HTTP
```

The LLM cannot pass `userId`, tokens, HTTP methods, or URLs. `AiToolExecutionContext` carries the authenticated `OAuthToken` and `UserId` from `GeneratePlaylistService`.

Configurable limits (`app.ai.max-tool-iterations`, `app.ai.tool-timeout-seconds`) bound the loop. Circuit-breaker fallback still searches via `PlaylistIntentSearchMapper` + the same search tool (no second HTTP path), then Java creates the playlist.

### Tool lifecycle (`search_spotify_tracks`)

| | |
|--|--|
| **When to use** | User wants tracks by artist, title, album, genre, and/or era |
| **When not to use** | Creating playlists, adding items, accessing another user, raw HTTP |
| **Required** | At least one of artist, track, album, genre, yearFrom/yearTo |
| **Optional** | Remaining filters; `limit` (default 10, max 30) |
| **Errors** | Validation (bad years, URLs, empty criteria); unknown tool; Spotify 4xx/5xx/429; empty results (structured empty list, not a crash); max iterations; planner timeout |

### Security boundaries

* Tool name must be on the dispatcher allow-list
* Arguments treated as untrusted (`TrackSearchCriteria` rejects URLs / API paths)
* Current Spotify user always from the application security context
* Intent extraction `ChatClient` has **no** tools registered (planning registers the three callbacks per call)
* Logs: prompt length, tool name, iteration count, correlation id; no access/refresh tokens

## Spotify Playlist Mutation Tools

The LLM may request playlist create and track add **only** through named application tools. It never calls Spotify HTTP and never constructs URLs.

### `create_spotify_playlist`

| | |
|--|--|
| **Purpose** | Create an empty playlist for the currently authenticated user |
| **Input** | `{ name, description? }` — no user id, token, or URL |
| **Output** | `{ playlistId, playlistUrl, name }` |
| **When to use** | Enough candidates exist and no playlist has been created yet |
| **Rejected** | Empty name, name &gt; 100 chars, description &gt; 300 chars, URLs, second create in the same request |
| **Auth** | Owner and OAuth token come from `AiToolExecutionContext` |

### `add_tracks_to_playlist`

| | |
|--|--|
| **Purpose** | Append selected track IDs to the playlist created in this request |
| **Input** | `{ playlistId, trackIds[] }` |
| **Output** | `{ playlistId, addedTrackCount, skippedDuplicateCount }` |
| **When to use** | After create succeeded; track IDs taken from search candidates |
| **Rejected** | Missing playlist id, empty track list, invalid Spotify track IDs, IDs not returned by search in this session, more than 30 IDs, URLs, playlist not created in this session |
| **Auth** | Session playlist id must match; Spotify GET confirms the token can access it |

### Candidate track trust boundary

Spotify returns candidate tracks via `search_spotify_tracks`; those URIs are stored on `AiToolExecutionContext`.  
`add_tracks_to_playlist` accepts only IDs that appear in that candidate set. Syntactically valid but unseen IDs are rejected — the LLM cannot invent track IDs.

### Playlist ID lifecycle

The create tool stores the returned playlist on **request-scoped** `AiToolExecutionContext` (constructed once per `planPlaylist` call). `add_tracks_to_playlist` accepts the LLM-supplied id only if it equals that session id, then confirms accessibility with `SpotifyClientPort.getPlaylist`. This avoids relying on conversation text and does not use global mutable state.

### Idempotency / duplicates

Track URIs added in the current request are recorded on the same context. A second `add_tracks_to_playlist` with the same IDs skips those URIs and does not call Spotify for them (`skippedDuplicateCount`). We do not yet de-dupe against the remote playlist snapshot; a process restart could still append duplicates.

### Authorization boundary

* The model never supplies the Spotify user or OAuth token.
* The model cannot target an arbitrary playlist: only the one created in this workflow.
* Spotify 403/404 on playlist lookup is mapped to an application unauthorized error.
* Expired tokens (401) and missing scopes (403 on mutation) stay as `SpotifyApiException` / adapter handling — never raw Spotify payloads in the API response.

### Tool orchestration

The bounded Spring AI loop can run sequences such as:

1. `search_spotify_tracks` (one or more times)
2. `create_spotify_playlist`
3. `add_tracks_to_playlist`

There is no hard-coded search count. If the model creates and adds, `GeneratePlaylistService` returns that playlist. If it only searches (or the OpenAI circuit breaker opens), Java still round-robin-selects tracks and calls `createPlaylist`. Creating without adding is a validation failure, not a silent Java fill-in.

```mermaid
sequenceDiagram
    participant User
    participant AI as Spring AI ChatClient
    participant Dispatcher as AiToolDispatcher
    participant Spotify as Spotify adapter

    User->>AI: prompt
    AI->>Dispatcher: search_spotify_tracks(...)
    Dispatcher->>Spotify: semantic search
    Spotify-->>AI: candidate tracks
    AI->>Dispatcher: create_spotify_playlist(name, description)
    Dispatcher->>Spotify: POST /me/playlists
    Spotify-->>AI: playlistId
    AI->>Dispatcher: add_tracks_to_playlist(playlistId, trackIds)
    Dispatcher->>Spotify: POST /playlists/{id}/items
    Spotify-->>AI: addedTrackCount
    AI-->>User: PlaylistGenerationResult
```

### A. Search-only fallback (Java still creates)

```mermaid
sequenceDiagram
    participant User
    participant Generate as GeneratePlaylistService
    participant LLM as Spring AI ChatClient
    participant Dispatcher as AiToolDispatcher
    participant Tool as SearchSpotifyTracksTool
    participant Spotify as SpotifyTrackSearcher

    User->>Generate: prompt
    Generate->>Generate: extract PlaylistIntent
    Generate->>LLM: plan with search, create, add
    LLM->>Dispatcher: search_spotify_tracks(artist, yearFrom, yearTo, limit)
    Dispatcher->>Tool: execute(request, context with OAuth token)
    Tool->>Spotify: TrackSearchCriteria (no URL)
    Spotify-->>Tool: tracks
    Tool-->>LLM: TrackSearchToolResult
    LLM-->>Generate: done without create
    Generate->>Generate: compose + create playlist via SpotifyClientPort
```

### B. Multi-step search then mutate

```mermaid
sequenceDiagram
    participant LLM as Spring AI ChatClient
    participant Dispatcher as AiToolDispatcher
    participant Spotify as Spotify adapter

    LLM->>Dispatcher: search_spotify_tracks(artist=Arctic Monkeys)
    Dispatcher->>Spotify: semantic search
    Spotify-->>LLM: tracks
    LLM->>Dispatcher: search_spotify_tracks(genre=indie rock, yearFrom=2000, yearTo=2009)
    Dispatcher->>Spotify: semantic search
    Spotify-->>LLM: tracks
    LLM->>Dispatcher: create_spotify_playlist(name)
    Dispatcher->>Spotify: create empty playlist
    Spotify-->>LLM: playlistId
    LLM->>Dispatcher: add_tracks_to_playlist(playlistId, trackIds)
    Dispatcher->>Spotify: add items
    Note over LLM,Dispatcher: Stop when complete or max-tool-iterations
```


## AI Integration Design

### Why Structured Outputs?

Free-form AI text is avoided because:
1. **Type safety** — domain models require validated fields
2. **Predictability** — Spotify search needs known parameters
3. **Testability** — JSON schemas validated in contract tests
4. **Versioning** — schema changes are explicit

### Prompt Versioning

- Templates stored as classpath resources: `prompts/intent-extraction-v1.txt`
- Version configured via `app.ai.prompt-version`
- New versions create new files — existing versions are never mutated
- Version logged in audit trail for reproducibility

### Prompt Testing

| Test Type | Purpose |
|-----------|---------|
| Template rendering | Verify placeholder substitution |
| Contract tests | Validate JSON schema compliance |
| Golden-file tests | Compare output against expected fixtures |
| Integration tests | Optional real API calls with recorded responses |

## Spotify Integration Design

See **[docs/SPOTIFY_API.md](SPOTIFY_API.md)** for the full compliance guide. Summary:

### Authorization

- **Authorization Code + PKCE** (Spring Security default) on secure backend
- Redirect URI: `http://127.0.0.1:{port}/login/oauth2/code/spotify` locally; HTTPS in production
- **Minimum scopes:** `playlist-modify-private`, `playlist-modify-public`, `playlist-read-private`

### Endpoints (OpenAPI)

| Operation | Path |
|-----------|------|
| Create playlist | `POST /me/playlists` |
| Add items | `POST /playlists/{id}/items` |
| Replace items | `PUT /playlists/{id}/items` |
| Search | `GET /search?q=...&type=track` |

Deprecated `/tracks` and `/users/{id}/playlists` paths are **not used**.

### Token Refresh

1. Check `OAuthToken.isExpired()` before API calls
2. `SpotifyTokenRefreshService.refresh()` via token endpoint
3. On invalid refresh token → `401 REAUTH_REQUIRED` → `/oauth2/authorization/spotify`

### Retry & Rate Limiting

| Scenario | Strategy |
|----------|----------|
| 429 | `SpotifyRateLimitInterceptor` — wait for `Retry-After` + buffer |
| 5xx | Circuit breaker + exponential backoff |
| 401 | Token refresh once, then re-auth |
| 4xx (except 429) | Fail with `error.message` from Spotify |

### Developer Terms

- No prolonged caching of Spotify catalog data
- Attribute content to Spotify in UI
- Do not use Spotify data to train ML models

## Database Design

| Table | Purpose | Key Indexes |
|-------|---------|-------------|
| `users` | User aggregate + OAuth tokens | `spotify_user_id` (unique) |
| `generation_requests` | Request lifecycle tracking | `user_id`, `status`, `correlation_id` |
| `generation_history` | User history read model | `user_id, created_at DESC` |
| `audit_log` | Compliance audit trail | `correlation_id`, `occurred_at DESC` |

See Flyway migration `V1__initial_schema.sql` for full DDL.

## Security

| Decision | Rationale |
|----------|-----------|
| Spotify OAuth2 only | No custom auth — delegate to Spotify |
| CSRF enforced on every state-changing request, including `/api/**` | The API is authenticated by a session cookie the browser sends automatically |
| Tokens encrypted at rest | OAuth tokens are sensitive credentials |
| Secrets via env vars | Never committed — `.env.example` documents required vars |
| CORS configured per environment | SPA frontend on separate origin; explicit origins only |

### CSRF protection (cookie-to-header)

**Threat.** Cross-site request forgery (CSRF): a malicious page makes the victim's browser send a request to this API. The browser attaches the `JSESSIONID` session cookie automatically, so without a second check the server can't tell the forged request from a real one.

**Why CORS is not enough.** CORS controls whether a script on another origin may *read* a response. It doesn't stop a request from being *sent*:
- An HTML form POST is a "simple" request that never triggers a CORS preflight.
- A misconfigured origin list, or a future endpoint that accepts form content types, would reopen the hole.

CSRF tokens are the actual defence; CORS is defence in depth.

**Mechanism** (Spring Security 6.3, `SecurityConfig`):

| Piece | Role |
|-------|------|
| `CookieCsrfTokenRepository.withHttpOnlyFalse()` | Stores the token in the `XSRF-TOKEN` cookie (`Path=/`, `SameSite=Lax`, `Secure` when the request is HTTPS, readable by JavaScript) |
| `SpaCsrfTokenRequestHandler` | Accepts the raw cookie value or a masked token in the `X-XSRF-TOKEN` header; form parameter `_csrf` must be masked |
| `CsrfCookieFilter` | Resolves the deferred token on every request, so the cookie is re-issued as soon as it is missing |
| `GET /api/v1/csrf` | Public. Returns `{headerName, parameterName, token}` (masked token) and sets the cookie. Contains no session or OAuth data and creates no session |

`CsrfFilter` compares the decoded header value with the cookie value. An attacker's page can make the browser *send* the cookie but cannot *read* it (same-origin policy), so it can't produce the matching header. POST, PUT, PATCH and DELETE require the token, and so does `POST /logout`. GET, HEAD, OPTIONS and TRACE do not. OAuth2's own `state` parameter and PKCE checks are unchanged.

Spring Security 6.3 has no `csrf().spa()` shortcut (that arrived in 7.x). The handler and filter above are the 6.x equivalent.

**Authentication cookie vs CSRF cookie**

| | `JSESSIONID` (authentication) | `XSRF-TOKEN` (CSRF) |
|---|---|---|
| Proves | Who the user is | That the request came from our frontend |
| Readable by JavaScript | No (`HttpOnly`) | Yes, by design |
| `SameSite` | `Lax` (still sent on the redirect back from Spotify) | `Lax` |
| `Secure` | `SESSION_COOKIE_SECURE` (must be `true` on HTTPS) | Follows request scheme |
| Useful to an attacker alone | Yes (session hijack) | No: needs the matching cookie in the victim's browser |

**Frontend contract.**
- **Same-site frontend** (the bundled `index.html`, or a dev server on another port of `127.0.0.1`): read `XSRF-TOKEN` from `document.cookie` and send it as `X-XSRF-TOKEN` on every POST, PUT, PATCH and DELETE.
- **Frontend that can't read the API's cookies** (different domain): call `GET /api/v1/csrf` with `credentials: 'include'` and send the returned `token` in `headerName`.

**Token lifecycle.**
- **Anonymous visit:** the first response sets `XSRF-TOKEN`, without creating a session.
- **Spotify login:** Spring Security's `CsrfAuthenticationStrategy` clears the pre-login token, which prevents token fixation. The next request (the redirect to `/?logged_in=true`) receives a new cookie via `CsrfCookieFilter`.
- **Logout:** `CsrfLogoutHandler` clears the token. The next request receives a new one.
- **SPAs:** keep no in-memory token across login or logout. Re-read the cookie, or call `GET /api/v1/csrf`, before the next write. A `403` on a write usually means a stale token: refresh it once and retry.

**Configuring frontend origins.** Set `CORS_ALLOWED_ORIGINS` (maps to `app.cors.allowed-origins`) to a comma-separated list of exact origins, e.g. `https://app.example.com`.
- Wildcards are rejected at startup, because credentials are enabled.
- CORS covers `/api/**` with methods `GET, POST, PUT, DELETE, OPTIONS`, request headers `Content-Type, X-XSRF-TOKEN, X-Correlation-Id`, and credentials enabled.
- Spring Security applies this mapping via `cors()`, so preflight requests are answered before authentication.

## Preference feedback

Satisfaction feedback and a saved preference are separate. `POST /api/v1/users/me/preferences/feedback` counts `satisfied` and discards `comment`. Only `rememberThis` is stored, as a `PENDING` `PreferenceMemory` created by `PreferenceMemory.suggestedFromFeedback`. The user confirms or rejects it:

| Method | Path | Result |
|--------|------|--------|
| `POST` | `/api/v1/users/me/preferences/feedback` | `200`. `suggestion` is set when a pending preference was created or already existed |
| `GET` | `/api/v1/users/me/preferences/suggestions` | Pending suggestions of the authenticated user |
| `POST` | `/api/v1/users/me/preferences/suggestions/{id}/confirm` | `200` confirmed memory. No embedding is generated |
| `POST` | `/api/v1/users/me/preferences/suggestions/{id}/reject` | `204` |

`PENDING → CONFIRMED` and `PENDING → REJECTED` are the only transitions. Repeating the same decision is idempotent. The opposite direction returns `409`. Another user's id returns `404`, because lookup and update both include `user_id` from `CurrentUserPort`. The body cannot name a user.

The comment never leaves the HTTP DTO. The application command has `satisfied` and `rememberThis` only, so it cannot be written to PostgreSQL, logs, metrics, or a later embedding request.

These POSTs use the same CSRF rule as every other state-changing `/api/**` call. There is no exclusion.

Confirmed rows are the canonical text. Phase 4 can add embeddings beside them. A failed embedding must not remove or hide the confirmed memory; this phase does not call an embedding provider, so the row is already durable on confirm.

Aggregate counters (no user, comment, or preference-text labels): `preference.feedback.submissions`, `preference.feedback.satisfied`, `preference.feedback.unsatisfied`, `preference.suggestions.created`, `preference.suggestions.confirmed`, `preference.suggestions.rejected`. Prometheus appends `_total`.

```mermaid
sequenceDiagram
  participant U as User
  participant C as Feedback Controller
  participant F as Feedback Service
  participant CU as CurrentUserPort
  participant M as PreferenceMemoryRepositoryPort
  U->>C: POST /feedback
  C->>F: satisfied + rememberThis
  F->>CU: getCurrentUserId()
  F->>M: insert PENDING suggestion
```

```mermaid
sequenceDiagram
  participant U as User
  participant C as Confirm endpoint
  participant F as Suggestion Service
  participant M as User-scoped repository
  U->>C: POST /suggestions/{id}/confirm
  C->>F: confirm(id)
  F->>M: findByIdAndUserId
  F->>F: domain confirm()
  F->>M: updateFromPending
  M-->>F: CONFIRMED memory
```

## Observability

| Component | Endpoint/Metric |
|-----------|----------------|
| Health (liveness) | `/actuator/health/liveness` |
| Health (readiness) | `/actuator/health/readiness` |
| Spotify connectivity | `/actuator/health/spotify` |
| OpenAI connectivity | `/actuator/health/openai` |
| Prometheus metrics | `/actuator/prometheus` |
| Preference feedback | `preference_feedback_*_total`, `preference_suggestions_*_total` (no labels) |
| Correlation ID | `X-Correlation-Id` header + MDC |

## Feature Flags

Configured via `app.feature-flags.*`:
- `ai-refinement-enabled` — kill switch for refinement
- `conversational-history-enabled` — toggle history endpoint

## AI Candidate Selection

After Spotify search returns candidates, the preferred non-tool path is:

```mermaid
flowchart LR
  User --> Intent
  Intent --> Search
  Search --> Candidates
  Candidates --> AISelect[AI Candidate Selection]
  AISelect --> Validate[Java Validation]
  Validate --> Create[create playlist]
  Create --> Result
```

### Architectural decision

Candidate ranking is an **internal AI planning step** (`AiCandidateSelectionPort`), not a Spotify tool.

| Concern | Owner |
|---------|--------|
| Retrieve catalog matches | `search_spotify_tracks` / Spotify |
| Rank / choose among candidates | LLM via `AiCandidateSelectionPort` |
| Enforce trust + limits | Java (`CandidateSelectionValidator`) |
| Mutate playlist | Spotify via ports |

Selection is reasoning over already-fetched data — it has no side effects and must not introduce new Spotify IDs.

### Compact candidate DTO

`CandidateTrackView` fields: `id`, `name`, `artist`, `album`, `durationMs`, `releaseYear`.  
At most 40 unique candidates are presented (deduped by URI) to control context size.

### Track-count policy (Java)

| AI proposes | Application |
|-------------|-------------|
| Unknown / URL ids | Discarded (`rejectedUnknown`) |
| Duplicates | First kept |
| More than requested | Truncated to `maxTracks` |
| Fewer than requested | Accepted when candidates are scarce |
| Empty after validation | Deterministic round-robin fallback |

### Paths

1. **Tools finished create+add** — return that playlist (add tool already enforces session candidates).
2. **Search-only / circuit-breaker candidates** — AI selection → validate → `createPlaylist`.
3. **AI selection failure or empty** — `PlaylistCompositionService.selectRoundRobin` fallback.

Prompt: `prompts/candidate-selection-v1.txt` (guidance only; Java validation is authority).

## Hexagonal dependency direction

```mermaid
flowchart TB
  subgraph infra [Infrastructure]
    Web[REST / Security]
    Spotify[Spotify adapters]
    AI[Spring AI adapters]
    JPA[JPA / Flyway]
  end
  subgraph app [Application]
    UC[Use cases / tools]
    Ports[Outbound ports]
  end
  subgraph dom [Domain]
    Model[Aggregates / VOs / rules]
  end
  Web --> UC
  UC --> Ports
  Ports -.->|implemented by| Spotify
  Ports -.->|implemented by| AI
  Ports -.->|implemented by| JPA
  UC --> Model
```

Rules enforced by ArchUnit (`HexagonalArchitectureTest`):

* `domain` → must not depend on `infrastructure` or Spring
* `application` → must not depend on `infrastructure` or Spring AI
* Application may use Spring stereotypes (`@Service`) and ports only

**Feature flags:** use cases depend on `FeatureFlagsPort`; `FeatureFlagsAdapter` binds `FeatureFlagProperties`.  
**Decision:** `AiProperties` stays infrastructure-only (consumed by AI adapters). Application services do not inject it.

## Authentication boundary

```mermaid
sequenceDiagram
  participant Browser
  participant Security as Spring Security OAuth2
  participant Principal as ApplicationUserPrincipal
  participant CurrentUser as CurrentUserPort
  participant Creds as SpotifyCredentialsPort
  participant Tools as AiToolExecutionContext

  Browser->>Security: Spotify OAuth login
  Security->>Principal: local UserId (no tokens in principal)
  Note over CurrentUser: SecurityContextCurrentUserAdapter
  CurrentUser->>Principal: resolve UserId
  Creds->>Creds: load/refresh token from User aggregate
  Creds->>Tools: OAuthToken + UserId (never from LLM args)
```

Identity flow:

1. Spotify OAuth establishes a session.
2. `ApplicationUserPrincipal` holds only `UserId` / profile display fields — **never** access/refresh tokens.
3. `CurrentUserPort` reads the principal from the security context.
4. `SpotifyCredentialsPort.ensureValidToken(User)` loads/refreshes tokens from persistence.
5. `GeneratePlaylistService` puts `UserId` + `OAuthToken` on `AiToolExecutionContext`.
6. Tool arguments cannot override user identity or credentials.

## Transaction boundaries

Database transactions cover **local persistence only**.

AI calls and Spotify HTTP are **not** wrapped in `@Transactional` on generate/create/add/list playlist services. Holding a DB connection open across external I/O increases lock time and couples Spotify latency to the connection pool.

Preference feedback uses `@Transactional` only around the memory insert and the status update. The satisfaction counters are incremented after that repository call. Confirming a suggestion does not call an embedding provider.

## Test environment architecture

```mermaid
flowchart LR
  subgraph unit [Unit tests]
    Mockito[Mockito ports]
  end
  subgraph http [Spotify HTTP tests]
    MWS[MockWebServer]
  end
  subgraph ctx [Spring context / OAuth]
    TestYml[application-test.yml]
    InMem[InMemoryUserRepository]
  end
  subgraph db [Persistence IT]
    TC[Testcontainers Postgres]
  end
  unit --> Mockito
  http --> MWS
  ctx --> TestYml
  ctx --> InMem
  db --> TC
```

| Suite | Needs Docker? | Real Spotify/AI? |
|-------|---------------|------------------|
| Domain / application / tool unit tests | No | No |
| MockWebServer Spotify HTTP tests | No | No |
| `contextLoads` + OAuth security IT | No | No |
| JPA / Flyway IT (`AbstractPersistenceIntegrationTest`) | Yes (skipped without Docker) | No |

Automated `mvn test` must not require developer credentials or a local Postgres instance.

## Package Tree

See the complete package tree in the project source. Every class contains JavaDoc describing its responsibility and TODO implementation notes.
