# Architecture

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
| `application.dto` | Command, query, and result DTOs |

**Rules:**
- Depends on domain layer and port interfaces only
- No framework-specific code (except `@Service`, `@Transactional`)
- Use cases are the single entry point for business operations

### Infrastructure Layer (`infrastructure/`)

Implements outbound ports and exposes inbound ports via HTTP adapters. All framework code lives here.

| Package | Responsibility |
|---------|---------------|
| `infrastructure.adapter.ai` | OpenAI integration (PromptTemplateProvider, AiIntentExtractor) |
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
        ├── AiClientPort.extractIntent()
        ├── PlaylistCompositionService.validateIntentFeasibility()
        ├── SpotifyClientPort.searchTracks()
        ├── PlaylistCompositionService.selectTracksForDuration()
        ├── SpotifyClientPort.createPlaylist()
        ├── GenerationRequestRepositoryPort.save()
        └── EventPublisherPort.publish(PlaylistCreatedEvent)
        │
        ▼
PlaylistResponse ← mapped from PlaylistGenerationResult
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
| CSRF disabled for `/api/**` | Stateless API with session auth for OAuth flow |
| Tokens encrypted at rest | OAuth tokens are sensitive credentials |
| Secrets via env vars | Never committed — `.env.example` documents required vars |
| CORS configured per environment | SPA frontend on separate origin |

## Observability

| Component | Endpoint/Metric |
|-----------|----------------|
| Health (liveness) | `/actuator/health/liveness` |
| Health (readiness) | `/actuator/health/readiness` |
| Spotify connectivity | `/actuator/health/spotify` |
| OpenAI connectivity | `/actuator/health/openai` |
| Prometheus metrics | `/actuator/prometheus` |
| Correlation ID | `X-Correlation-Id` header + MDC |

## Feature Flags

Configured via `app.feature-flags.*`:
- `ai-refinement-enabled` — kill switch for refinement
- `conversational-history-enabled` — toggle history endpoint

## Package Tree

See the complete package tree in the project source. Every class contains JavaDoc describing its responsibility and TODO implementation notes.
