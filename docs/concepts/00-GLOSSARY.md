# Glossary — words this project assumes you know

Read this first. Later files reuse these definitions without re-explaining every time.

---

## Software structure

### Application (the product)

The whole program you run: Spotify AI Playlist Generator. Not the same as the **application layer** (see below).

### Layer

A **horizontal slice** of the codebase with a rule: “this slice may depend on X, but not on Y.”

In this project there are three main layers:

| Layer | Package | Plain English |
|-------|---------|---------------|
| **Domain** | `com.gabriele.spotifyai.domain` | The business rules and nouns of the problem (playlist, track, user) with **no** Spring, HTTP, or database code |
| **Application** | `com.gabriele.spotifyai.application` | Use cases: “generate a playlist”, “login”, orchestrating domain + external systems through **ports** |
| **Infrastructure** | `com.gabriele.spotifyai.infrastructure` | The messy real world: REST, Spotify HTTP, Spring AI, JPA, OAuth, metrics |

Plus a small **shared** package for exceptions and logging helpers.

### Domain (layer)

“Domain” means **the problem space** (music playlists, intents, users) expressed as Java types and rules.

Examples in this repo:

- `Playlist`, `Track`, `PlaylistIntent`, `User`, `OAuthToken`
- `PlaylistCompositionService` (round-robin track picking)

**Domain code should not know** that Spotify is an HTTP API or that OpenAI exists. It only knows business ideas.

### Application layer / use case

A **use case** is one user-facing operation: “generate playlist from this prompt.”

Implemented as an application **service**, e.g. `GeneratePlaylistService`.

It:

1. loads the current user
2. refreshes tokens
3. calls AI ports
4. calls Spotify ports
5. returns a result DTO

It should **not** contain Spotify URL strings or Spring AI `ChatClient` types.

### Infrastructure

Everything that talks to the **outside**: browsers, Spotify, AI providers, Postgres, Prometheus.

If you delete infrastructure and keep domain + application ports, you still have a **testable core**. You just need fake adapters in tests.

---

## Hexagonal / ports & adapters vocabulary

### Hexagonal architecture (Ports & Adapters)

A style where the **core** (domain + application) does not depend on frameworks. Outside systems plug in through **ports** (interfaces) and **adapters** (implementations).

Imagine a hexagon: business logic in the middle; each side is a different technology plugged in.

```
        [Browser / REST controller]
                  │
                  ▼
           [Application use case]
             │            │
             ▼            ▼
      [Port interface] [Port interface]
             │            │
             ▼            ▼
      [Spotify adapter] [AI adapter]
```

### Port

A **Java interface** that says *what* the application needs, not *how*.

Two directions:

| Kind | Who defines it | Who calls it | Example |
|------|----------------|--------------|---------|
| **Outbound port** | Application | Use case calls it | `SpotifyClientPort.searchTracks(...)` |
| **Inbound port** | Application (optional) | Controller calls it | “generate playlist” API contract |

In this project, outbound ports live under `application/port/out/`.

**Analogy:** A wall socket is a port. You do not care if power comes from a dam or a battery — you care about the shape of the plug.

### Adapter

A **class that implements a port** using a real technology.

| Adapter | Implements | Technology |
|---------|------------|------------|
| `SpotifyAdapter` | `SpotifyClientPort` | Spotify Web API (HTTP) |
| `SpringAiPlannerAdapter` | `AiPlannerPort` | Spring AI / Groq |
| `SecurityContextCurrentUserAdapter` | `CurrentUserPort` | Spring Security |

**Driving adapters** push into the app (REST controllers).  
**Driven adapters** are called by the app (Spotify, DB, AI).

### Dependency Inversion Principle (DIP)

High-level policy (generate playlist) must not depend on low-level details (OkHttp, ChatClient).

Both depend on **abstractions** (ports).

So: `GeneratePlaylistService` depends on `SpotifyClientPort`, **not** on `SpotifyAdapter`. Spring wires the adapter at runtime.

### Controller

A class that receives **HTTP** requests and returns HTTP responses.

Example: `CreatePlaylistController` / playlist controllers under `infrastructure/web/controller`.

Responsibilities:

- map JSON ↔ command/result DTOs
- call a use case
- **not** contain playlist business rules or Spotify HTTP details

### DTO (Data Transfer Object)

A simple object used to **carry data across a boundary** (HTTP ↔ application, or AI ↔ application).

Examples: `GeneratePlaylistCommand`, `CandidateTrackView`, `AiTrackSelectionProposal`.

DTOs are not rich domain models: little or no behavior.

### Command / Query / Result

Naming pattern in the application layer:

- **Command** — input to change something (`GeneratePlaylistCommand`)
- **Query** — input to read something
- **Result** — output of a use case (`PlaylistGenerationResult`)

---

## Domain-Driven Design (DDD) vocabulary

### Aggregate

A cluster of objects treated as one unit for consistency. Example: `Playlist` with its list of `Track`s.

### Value object

An immutable object identified by **its values**, not a database id. Examples: `TrackId`, `YearRange`, `OAuthToken` fields as a value type.

### Entity

An object with **identity** that can change over time. Example: `User` with a stable `UserId`.

### Domain service

Logic that does not naturally belong to one entity. Example: `PlaylistCompositionService.selectRoundRobin(...)`.

### Invariant

A rule that must always be true. Example: “you cannot add a track id that was never returned by search in this session.”

---

## AI vocabulary (as used here)

### LLM (Large Language Model)

The remote model (OpenAI / Groq) that turns text into structured JSON or tool calls. **Untrusted** from a security perspective.

### Prompt

Instructions + data sent to the LLM. Stored as versioned files under `src/main/resources/prompts/` (e.g. `candidate-selection-v1.txt`).

### Structured output

Forcing the model to return **JSON matching a schema**, not free English paragraphs. Mapped into Java records.

### Tool / tool calling

The model may request that **your code** run a named function (`search_spotify_tracks`). Your dispatcher decides if that is allowed and how it runs.

### Intent extraction

First AI step: natural language → `PlaylistIntent` (title, artists, genres, years, max tracks).

### Planner

AI step that may call tools in a **bounded loop** (search / create / add).

### Candidate selection

AI step that picks track **ids** from a list Spotify already returned. No new Spotify HTTP for ranking itself.

---

## Security vocabulary

### OAuth2

Protocol where the user logs in at Spotify and your app receives tokens to act **on their behalf**.

### Access token / refresh token

- **Access token** — short-lived key for Spotify API calls
- **Refresh token** — longer-lived key to get a new access token

### Principal

The “who is logged in” object in Spring Security. In this app: `ApplicationUserPrincipal` holds **UserId**, not raw tokens.

### Scope

Permission string Spotify grants (e.g. `playlist-modify-private`).

### Trust boundary

A place where data crosses from **untrusted** (LLM, browser) to **trusted** (your validation). You must re-check everything at that line.

---

## Testing & quality vocabulary

### Unit test

Tests one class with dependencies **mocked** (fake). Fast, no network.

### Integration test

Tests several real components together (e.g. HTTP client + MockWebServer, or JPA + Testcontainers Postgres).

### Mock

A test double that records calls and returns stubbed answers (Mockito).

### MockWebServer

A local fake HTTP server (OkHttp) so Spotify adapter tests never hit the real Spotify API.

### Testcontainers

Library that starts a **real Postgres in Docker** for persistence tests.

### ArchUnit

A test library that checks **architecture rules** in Java (e.g. “domain must not import infrastructure”). If someone adds a bad import, `mvn test` fails.

### Circuit breaker

A resilience pattern: after repeated failures to an external API, temporarily **stop calling it** and fail fast / use fallback, then try again later.

---

## Configuration vocabulary

### `application.yml`

Spring Boot config file: URLs, timeouts, feature flags, OAuth client settings.

### `@ConfigurationProperties`

Java class bound to a YAML prefix (e.g. `AiProperties` ↔ `app.ai.*`).

### Feature flag

Config switch to enable/disable a behavior without redeploying code logic (e.g. refinement on/off).

### Flyway

Tool that runs versioned SQL migrations (`V1__...sql`) to evolve the database schema.

### JPA / Hibernate

Object-relational mapping: Java entities ↔ SQL tables. Used **only** in infrastructure in this project.

---

## Quick map: term → file in this repo

| Term | Example in repo |
|------|-----------------|
| Domain model | `domain/playlist/Playlist.java` |
| Use case | `application/service/GeneratePlaylistService.java` |
| Outbound port | `application/port/out/SpotifyClientPort.java` |
| Adapter | `infrastructure/adapter/spotify/SpotifyAdapter.java` |
| Controller | `infrastructure/web/controller/...` |
| AI tool | `application/tool/SearchSpotifyTracksTool.java` |
| ArchUnit | `architecture/HexagonalArchitectureTest.java` |
| Prompt | `resources/prompts/intent-extraction-v1.txt` |

When another concept doc says “see glossary,” it means this file.
