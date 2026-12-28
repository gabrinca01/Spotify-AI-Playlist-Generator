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
| Every class extending `AbstractPersistenceIntegrationTest` (`UserJpaRepositoryIntegrationTest`, `PreferencePersistenceIntegrationTest`) | **Yes**. Skipped if Docker is unavailable (`disabledWithoutDocker = true`) |

### Testcontainers and Docker compatibility

* **Version:** Testcontainers **1.21.4**, set via the `testcontainers.version` property in `pom.xml`. That one property drives both the explicit `testcontainers-bom` import and Spring Boot's own managed Testcontainers version, so `junit-jupiter`, `postgresql`, `jdbc`, `database-commons` and core `testcontainers` always resolve to the same release. Never put versions on individual Testcontainers dependencies.
* **Why 1.21.4:** Docker Engine 29 rejects Docker API versions below **1.44**. Testcontainers 1.20.x and earlier negotiate an older API version, get `400 Bad Request` from the daemon, conclude "no valid Docker environment", and **silently skip** every container test. 1.21.4 is the 1.x release that supports recent Docker Engines. The old `-Dapi.version=1.44` workaround is no longer needed.
* **Upgrades:** moving to Testcontainers 2.x renames modules and packages, so it needs its own migration.
* **Docker image:** `pgvector/pgvector:0.8.7-pg16-bookworm` (PostgreSQL 16 with pgvector 0.8.7). A local Compose volume created by `postgres:16-alpine` has to be recreated before this image can be used, and recreating it deletes local data. See `docs/DEPLOYMENT.md`. The tests themselves always start a throwaway container.

### Running PostgreSQL integration tests

```bash
# Docker Desktop / Docker Engine must be running
mvn test -Dtest='*IntegrationTest'                     # all integration tests
mvn test -Dtest=PreferencePersistenceIntegrationTest   # one class
```

They run against a throwaway PostgreSQL container with the real Flyway migrations and `ddl-auto: validate`.

**Check that they ran.** Surefire reports skipped tests as `Skipped: N`. A green build with skipped persistence tests means Docker was not reachable; look for `Could not find a valid Docker environment` in the output.

### CI requirements

* A Docker-capable runner: Linux with Docker Engine 29+ or compatible (GitHub-hosted `ubuntu-latest` works). The test JVM must be able to reach the daemon (`/var/run/docker.sock` or `DOCKER_HOST`).
* Pulls `pgvector/pgvector:0.8.7-pg16-bookworm` and `testcontainers/ryuk` from Docker Hub; pre-pull or mirror them if egress is restricted.
* CI should **fail** rather than skip when persistence tests are skipped, for example by checking that the surefire reports contain no skipped `*PersistenceIntegrationTest` or `*JpaRepositoryIntegrationTest`.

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

## Security tests and CSRF

State-changing requests (POST, PUT, PATCH, DELETE, including `/api/**` and `/logout`) require a CSRF token; see `docs/ARCHITECTURE.md`.

* **Ordinary controller tests:** add Spring Security's `.with(csrf())` to every POST, PUT, PATCH and DELETE. Omitting it returns `403`, which is the protection working, not a test bug.
* **`CsrfProtectionIntegrationTest`:** does **not** use the shortcut. It fetches real tokens from `GET /api/v1/csrf` and the `XSRF-TOKEN` cookie, so the production token repository and handler are exercised. It covers:
  - missing, invalid, raw and masked tokens;
  - logout;
  - CORS preflight;
  - a full Spotify OAuth callback, with Spotify's token and user-info endpoints replaced by test beans, to prove the token rotates on login and logout.
* **`PlaylistControllerCsrfTest`:** CSRF enforcement on an API POST using the production `SecurityConfig`.
* **`PreferenceFeedbackIntegrationTest`:** feedback, confirm and reject on the real security chain. Missing and invalid CSRF tokens return `403`. A valid token records feedback, confirms, or rejects. The general comment is absent from the response and from logs. Another user's suggestion id returns `404`.
* **`PreferenceFeedbackServiceTest`:** satisfaction metrics, pending creation, duplicate text, the confirm/reject lifecycle, the 50-memory cap, and cross-user access.
* **`PreferencePersistenceIntegrationTest`:** `PENDING`, `CONFIRMED` (with `confirmed_at`) and `REJECTED` round-trip in PostgreSQL, and a status update that does not match another user's id changes nothing.
* **`PreferenceFeedbackMetricsTest`:** the six preference counters increment and carry no tags.

## Running Tests

```bash
# Standard CI suite (deterministic; no real Spotify/AI; Docker only for Testcontainers ITs)
mvn clean test

# Personal testing console
cd frontend && npm test

# Single class
mvn test -Dtest=AddTracksToPlaylistToolTest

# Persistence ITs only (requires Docker)
mvn test -Dtest='*PersistenceIntegrationTest,*JpaRepositoryIntegrationTest'
```

The repository has no Maven wrapper (`mvnw`); use a local Maven 3.6.3+ installation.

## Architecture Tests

`HexagonalArchitectureTest` enforces:

* domain ↛ infrastructure / Spring
* application ↛ infrastructure / Spring AI
