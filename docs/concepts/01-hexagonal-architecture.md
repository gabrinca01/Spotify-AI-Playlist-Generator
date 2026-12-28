# 01 — Hexagonal architecture (layers, ports, adapters, ArchUnit)

**Prerequisites:** [00-GLOSSARY.md](00-GLOSSARY.md) (domain, port, adapter, DIP, controller).

---

## The problem this solves

Without structure, a playlist feature often becomes one giant class:

```text
PlaylistService
  - parse HTTP JSON
  - call OpenAI
  - build Spotify URLs
  - save to database with JPA
  - return JSON
```

That class is hard to test (needs Spring + network + DB), hard to change (Spotify tweak breaks AI code), and hard to explain in an interview.

**Hexagonal architecture** splits responsibilities so the **business core** does not know about HTTP frameworks.

---

## What we chose

```text
domain  ←  application (ports + use cases)  ←  infrastructure (adapters)
```

Dependency arrows point **inward** toward the domain:

- Infrastructure may depend on application and domain.
- Application may depend on domain and on **port interfaces** it defines.
- Domain depends on **nothing** outside itself (no Spring, no JPA, no Spotify SDK).

Formal record: **ADR-001** in `docs/adr/README.md`.

---

## What is the domain layer? (concrete)

**Domain** = Java types and rules for *music playlists and users*.

Examples:

| Class | Meaning |
|-------|---------|
| `Playlist` | A playlist owned by a user, with tracks |
| `Track` | A song snapshot (id, name, artists, …) |
| `PlaylistIntent` | What the user asked for in structured form |
| `TrackId` | Valid Spotify track identifier value object |
| `PlaylistCompositionService` | How to pick N tracks fairly from candidates |

Open `domain/playlist/` and you should see **zero** imports of `org.springframework` or `okhttp`.

If domain imported Spotify HTTP, every unit test would need the network. That is the smell hexagonal avoids.

---

## What is the application layer?

**Application** = “recipes” for user goals.

Example recipe: `GeneratePlaylistService.generate(...)`

1. Who is the current user? → `CurrentUserPort` / user repository port  
2. Is their Spotify token valid? → `SpotifyCredentialsPort`  
3. What did they mean? → `AiClientPort.extractIntent`  
4. Plan and execute searches → `PlaylistIntentSearchMapper` / `MandatorySearchService`  
5. AI-select tracks → `AiCandidateSelectionPort`  
6. Create playlist on Spotify → `SpotifyClientPort`  
7. Return `PlaylistGenerationResult`

The service speaks only in **ports** and **domain types**. It does not construct `https://api.spotify.com/...`.

### What is a use case?

A use case is that recipe: one meaningful operation from the product’s point of view.

Other use cases in this project include create playlist, add tracks, list playlists, refine, get history — each typically has a `*Service` class.

### What is a port here?

An interface under `application/port/out/`, for example:

```java
public interface SpotifyClientPort {
    // methods like search, createPlaylist, addTracks, getPlaylist...
}
```

`GeneratePlaylistService` has a field `SpotifyClientPort spotifyClientPort` — **not** `SpotifyAdapter`.

At runtime Spring injects the adapter. In unit tests, Mockito injects a mock.

---

## What is an adapter?

An adapter **implements** a port with real tech.

```text
SpotifyClientPort  (interface in application)
        ▲
        │ implements
        │
SpotifyAdapter     (class in infrastructure)
        │
        ▼
   HTTP calls to Spotify
```

Same idea for AI:

```text
AiPlannerPort  ←  SpringAiPlannerAdapter  ←  Spring AI ChatClient
```

### What is a controller then?

A **driving adapter**: the browser hits HTTP → controller → use case.

```text
POST /api/v1/playlists/generate
        → PlaylistController (infrastructure)
        → GeneratePlaylistCommand (DTO)
        → GeneratePlaylistService (application)
```

Controllers translate **wire format** (JSON, status codes). They should stay thin.

---

## What we rejected

### Rejected A — Controllers calling Spotify/OpenAI directly

```text
Controller → RestClient → api.spotify.com
Controller → ChatClient → Groq
```

**Why bad:** HTTP shape, auth, retries, and business rules tangle. You cannot unit-test “generate playlist” without starting the web layer and mocking HTTP at the wrong level.

### Rejected B — One fat `PlaylistService` that knows everything

HTTP + prompts + JPA entities + Spotify URLs in one class.

**Why bad:** Every change risks breaking unrelated concerns. Interviewers call this a **God class**.

### Rejected C — Domain entities annotated with JPA (`@Entity` on `Playlist`)

**Why bad:** Domain would depend on persistence framework. Swapping DB or testing without Hibernate becomes painful. We keep JPA entities in infrastructure and **map** to domain models.

---

## How ArchUnit enforces this

**ArchUnit** is a library whose tests fail if package dependencies violate your rules.

File: `src/test/java/.../architecture/HexagonalArchitectureTest.java`

Typical rules (conceptually):

- classes in `domain` must not depend on `infrastructure`
- classes in `application` must not depend on `infrastructure` or Spring AI packages

So if someone writes in a use case:

```java
import org.springframework.ai.chat.client.ChatClient; // forbidden
```

`mvn test` fails. Architecture becomes **executable documentation**.

---

## Mental model for interviews

> “We use hexagonal architecture so the generate-playlist use case depends on interfaces like `SpotifyClientPort` and `AiClientPort`. Controllers and Spotify/AI SDKs live in infrastructure as adapters. ArchUnit keeps domain and application free of framework leakage.”

---

## Where to look in the repo

| Topic | Path |
|-------|------|
| Architecture overview | `docs/ARCHITECTURE.md` |
| ArchUnit rules | `.../architecture/HexagonalArchitectureTest.java` |
| Use case | `application/service/GeneratePlaylistService.java` |
| Ports | `application/port/out/` |
| Adapters | `infrastructure/adapter/` |
| ADR | `docs/adr/README.md` → ADR-001 |

---

## Self-check questions

1. Can domain call `SpotifyAdapter`? (**No.**)
2. Can infrastructure call domain? (**Yes.**)
3. Is a port an interface or a class? (**Interface.**)
4. Is a controller domain logic? (**No — driving adapter.**)
