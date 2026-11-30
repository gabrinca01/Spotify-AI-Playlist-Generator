# 15 — Testing strategy (what each kind of test is for)

**Prerequisites:** [00-GLOSSARY.md](00-GLOSSARY.md), [01-hexagonal-architecture.md](01-hexagonal-architecture.md).

Also read: `docs/TESTING.md`.

---

## Goal of the suite

`./mvnw test` should:

- prove business rules and architecture  
- **not** require your Spotify or Groq credentials  
- **not** require a manually installed local Postgres for the default path  
- stay deterministic (same input → same assertion)

---

## Kinds of tests (plain English)

### 1. Domain / application unit tests

**What:** Call a class with Mockito mocks for ports.

**Example:** `GeneratePlaylistServiceTest` stubs `AiPlannerPort`, `AiCandidateSelectionPort`, `SpotifyClientPort`.

**Why:** Fast feedback; tests policy (fallback, truncation, unknown ids) without network.

### 2. Tool / validator tests

**What:** `CandidateSelectionValidatorTest`, `AddTracksToPlaylistToolTest`, dispatcher tests.

**Why:** Security boundaries deserve explicit cases (unknown id, duplicate, wrong playlist id).

### 3. ArchUnit

**What:** `HexagonalArchitectureTest`.

**Why:** Dependency rules fail the build if someone imports infrastructure into domain.

### 4. MockWebServer (Spotify HTTP)

**What:** Start a local fake HTTP server; point the Spotify client at it; assert request paths/bodies and parse responses.

**Why:** Tests real HTTP client behavior without Spotify.

### 5. Spring context / OAuth security IT

**What:** Slice or full context with `application-test.yml`, in-memory user repo, etc.

**Why:** Security filter chain and wiring.

### 6. Testcontainers Postgres

**What:** Real DB + Flyway for persistence mapping tests.

**Why:** Catch SQL/JPA issues. May skip if Docker unavailable.

---

## What we reject in normal CI

| Practice | Why reject |
|----------|------------|
| Calling live OpenAI/Groq in `mvn test` | Flaky, costly, needs secrets |
| Calling live Spotify in `mvn test` | Same |
| Tests that only “start Spring” with no assertions | Weak signal |

Optional manual/exploratory live calls can exist outside the default suite — they are not the quality gate.

---

## How this reinforces architecture

Because use cases depend on **ports**, unit tests replace adapters with mocks easily.

Because Spotify HTTP is behind an adapter, MockWebServer replaces the real host.

Because AI is behind ports, adapters parse **fixture JSON** instead of calling the cloud (`SpringAiCandidateSelectionAdapterTest` style).

---

## Interview answer

> “We test decisions, not just coverage. Unit tests mock ports; ArchUnit guards layers; MockWebServer covers Spotify HTTP; Testcontainers covers Postgres when Docker is available. The default suite never calls real AI or Spotify.”

---

## Where to look

- `docs/TESTING.md`
- `src/test/java/...`
- `docs/ARCHITECTURE.md` → Test environment architecture
