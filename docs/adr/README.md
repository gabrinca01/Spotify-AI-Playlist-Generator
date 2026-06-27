# ADR-001: Hexagonal Architecture with Feature-Based Packages

## Status

Accepted

## Context

The application must demonstrate senior-level architectural maturity for portfolio/recruiting purposes. We need clear separation of concerns, testability, and maintainability.

## Decision

Adopt Hexagonal Architecture (Ports & Adapters) with feature-based package organization within each layer:

- `domain/` — pure business logic
- `application/` — use cases and port interfaces
- `infrastructure/` — adapters and framework code

## Consequences

**Positive:**
- Domain layer is fully unit-testable without Spring
- External integrations (Spotify, OpenAI) are swappable via port interfaces
- Clear dependency direction enforced by package structure

**Negative:**
- More classes and indirection than a simple layered architecture
- MapStruct mappers add boilerplate between layers

---

# ADR-002: Structured AI Outputs Over Free-Form Text

## Status

Accepted

## Context

AI integration must be production-grade, not a demo. Free-form text responses from LLMs are unpredictable and hard to test.

## Decision

Use structured JSON outputs from AI models, mapped to domain `PlaylistIntent` via `StructuredOutputMapper`. Prompt templates versioned as classpath resources.

## Consequences

**Positive:**
- Type-safe intent extraction with validation at boundary
- Contract tests verify schema compliance without API calls
- Prompt changes are versioned and auditable

**Negative:**
- Requires careful prompt engineering for JSON compliance
- Schema evolution needs backward-compatible versioning

---

# ADR-003: PostgreSQL with Flyway Migrations

## Status

Accepted

## Context

Generation history, audit trail, and OAuth token storage require durable persistence.

## Decision

Use PostgreSQL 16 with Flyway for schema management. JPA entities in infrastructure layer only — domain models remain persistence-agnostic.

## Consequences

**Positive:**
- Version-controlled schema evolution
- JSONB for flexible intent storage
- Testcontainers enables integration testing with real PostgreSQL

**Negative:**
- JPA entity ↔ domain mapping overhead via MapStruct
- `ddl-auto: validate` requires Flyway to run before JPA starts

---

# ADR-004: Spotify OAuth2 via Spring Security

## Status

Accepted

## Context

Users authenticate via Spotify. We need secure token management including refresh.

## Decision

Use Spring Security OAuth2 Client with Spotify as the identity provider. Store tokens encrypted in PostgreSQL. Refresh transparently before API calls.

## Consequences

**Positive:**
- Battle-tested OAuth2 flow via Spring Security
- No custom auth code to maintain
- Spotify tokens enable direct API calls on user's behalf

**Negative:**
- Session-based OAuth flow requires CSRF consideration
- Token encryption adds complexity to persistence layer

---

# ADR-005: API Versioning via URL Path

## Status

Accepted

## Context

API will evolve. Clients need stability guarantees.

## Decision

Version all REST endpoints under `/api/v1/`. New breaking changes require `/api/v2/`.

## Consequences

**Positive:**
- Explicit versioning visible in URLs
- Multiple versions can coexist during migration

**Negative:**
- URL path versioning can lead to controller duplication across versions

---

# ADR-006: Resilience4j for External Service Protection

## Status

Accepted

## Context

Spotify and OpenAI APIs can fail, rate-limit, or become slow. Cascading failures must be prevented.

## Decision

Use Resilience4j circuit breakers and retry policies on Spotify and OpenAI adapters. Configuration in `application.yml`.

## Consequences

**Positive:**
- Automatic failure detection and recovery
- Configurable retry with exponential backoff
- Metrics integration via Micrometer

**Negative:**
- Circuit breaker tuning requires production traffic data
- Fallback methods must be carefully designed (fail, not degrade silently)

---

# ADR-007: Spotify Web API Compliance

## Status

Accepted

## Context

Spotify imposes strict requirements on OAuth flows, redirect URIs, scopes, endpoint usage, rate limits, and Developer Terms of Service.

## Decision

1. Use **Authorization Code + PKCE** (Spring Security default) with Client Secret on backend only
2. Redirect URIs: `http://127.0.0.1` for local dev; HTTPS in production — never `localhost`
3. Request **minimum scopes** for playlist create/read/modify only
4. Use **non-deprecated** endpoints: `/playlists/{id}/items`, `POST /me/playlists`
5. Handle **429** via `Retry-After` in `SpotifyRateLimitInterceptor` — not blind retry
6. Parse **ErrorObject** (`error.status`, `error.message`) for user feedback
7. Document compliance in `docs/SPOTIFY_API.md`; canonical paths in `SpotifyApiPaths`

## Consequences

**Positive:**
- Aligns with Spotify platform policies and avoids deprecated APIs
- Predictable error and rate-limit behavior

**Negative:**
- Search `limit` max is 10 per request — more pagination calls needed
- Stricter redirect URI setup for local development
