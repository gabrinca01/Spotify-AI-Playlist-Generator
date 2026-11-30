# Testing Strategy

## Philosophy

Tests prove architectural decisions, not just code coverage:

1. **Domain tests are pure** — no Spring, no mocks, no database
2. **Application tests mock ports** — verify orchestration, not integration
3. **Adapter tests are deterministic** — MockWebServer for Spotify HTTP; Mockito for AI
4. **Web/security tests verify HTTP contract** — status codes, validation, auth without a real Spotify login
5. **Persistence ITs use Testcontainers** — real PostgreSQL + Flyway when Docker is available

## Test Pyramid

```
        ┌──────────┐
        │  E2E (few)│  Manual / live credentials only
        ├──────────┤
        │ Integration│  DB (Testcontainers), MockWebServer, Spring context
        ├────────────┤
        │   Unit (many)│  Domain, use cases, tools, mappers
        └──────────────┘
```

## What requires Docker?

| Test | Docker |
|------|--------|
| Most of `mvn test` | **No** |
| `UserJpaRepositoryIntegrationTest` (extends `AbstractPersistenceIntegrationTest`) | **Yes** — skipped if Docker is unavailable (`disabledWithoutDocker = true`) |

## What must NOT run in CI automatically

* Real Spotify Web API calls
* Real OpenAI / Groq calls
* A developer’s local PostgreSQL

Live/manual integration tests (if added later) must be explicitly tagged and excluded from the default suite.

## Package Structure

```
src/test/java/com/gabriele/spotifyai/
├── architecture/                    # ArchUnit hexagonal rules
├── domain/                          # Pure unit tests
├── application/service|tool/        # Use case / tool tests (mocked ports)
├── infrastructure/
│   ├── adapter/ai/                  # Prompt / mapper unit tests (no live AI)
│   ├── adapter/spotify/             # MockWebServer HTTP + mapper tests
│   ├── adapter/persistence/         # Testcontainers PostgreSQL
│   ├── security/                    # OAuth security IT (no real Spotify login)
│   └── web/controller/              # WebMvc slice tests
└── SpotifyAiPlaylistGeneratorApplicationTests.java
```

## Test Naming Convention

```
should{ExpectedBehavior}When{Condition}
```

## Mocking Strategy

| Layer | Mock / stub | Real |
|-------|-------------|------|
| Domain | Nothing | Everything |
| Application | Outbound ports | Domain services |
| Spotify HTTP IT | MockWebServer | RestClient adapters, mappers, error handler |
| AI | Mockito `ChatClient` / ports | Prompt templates, mappers |
| Spring context (`test`+`oauth`) | OpenAI autoconfig excluded | Security filter chain, `CurrentUserPort`, in-memory user repo |
| Persistence IT | Nothing | PostgreSQL via Testcontainers + Flyway |

## Test Profile (`application-test.yml`)

* Excludes DataSource / JPA / Flyway / OpenAI autoconfiguration for fast context tests
* Stub Spotify OAuth client registration (no real credentials)
* Test token-encryption key
* `InMemoryUserRepositoryAdapter` (`@Profile("test")`) replaces JPA user persistence
* `SecurityContextCurrentUserAdapter` remains active (real identity boundary)

## Running Tests

```bash
# Standard CI suite (deterministic; no real Spotify/AI; Docker only for Testcontainers ITs)
mvn test

# Single class
mvn test -Dtest=AddTracksToPlaylistToolTest

# Persistence IT only (requires Docker)
mvn test -Dtest=UserJpaRepositoryIntegrationTest
```

## Architecture Tests

`HexagonalArchitectureTest` enforces:

* domain ↛ infrastructure / Spring
* application ↛ infrastructure / Spring AI
