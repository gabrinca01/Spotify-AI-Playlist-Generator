# Testing Strategy

## Philosophy

Tests prove architectural decisions, not just code coverage:

1. **Domain tests are pure** — no Spring, no mocks, no database
2. **Application tests mock ports** — verify orchestration, not integration
3. **Adapter tests verify mapping** — contract tests for AI, integration tests for DB
4. **Web tests verify HTTP contract** — status codes, validation, auth

## Test Pyramid

```
        ┌──────────┐
        │  E2E (few)│  Full flow with Testcontainers
        ├──────────┤
        │ Integration│  DB repos, adapter mapping
        ├────────────┤
        │   Unit (many)│  Domain, use cases, mappers
        └──────────────┘
```

## Package Structure

```
src/test/java/com/gabriele/spotifyai/
├── domain/                          # Pure unit tests
│   └── playlist/PlaylistTest.java
├── application/service/             # Use case tests (mocked ports)
│   └── GeneratePlaylistServiceTest.java
├── infrastructure/
│   ├── adapter/ai/                # Contract tests (golden files)
│   │   └── StructuredOutputMapperTest.java
│   ├── adapter/persistence/         # Integration tests (Testcontainers)
│   │   ├── AbstractPersistenceIntegrationTest.java
│   │   └── UserJpaRepositoryIntegrationTest.java
│   └── web/controller/              # Web slice tests
│       └── PlaylistControllerTest.java
└── SpotifyAiPlaylistGeneratorApplicationTests.java  # Context load
```

## Test Naming Convention

```
should{ExpectedBehavior}When{Condition}
```

Examples:
- `shouldCreatePlaylistWhenIntentIsValid()`
- `shouldFailWhenSpotifyTokenIsExpired()`
- `shouldFailWhenAiServiceIsUnavailable()`
- `shouldPublishPlaylistCreatedEventOnSuccess()`
- `shouldReturn400WhenPromptIsTooShort()`
- `shouldEnforceUniqueSpotifyUserIdConstraint()`

## Mocking Strategy

| Layer | Mock | Real |
|-------|------|------|
| Domain | Nothing | Everything |
| Application | All outbound ports | Domain services |
| Infrastructure (unit) | External APIs | Mappers, validators |
| Infrastructure (integration) | Nothing | PostgreSQL via Testcontainers |
| Web | Use cases | Controller, validation, security |

## Testcontainers

PostgreSQL container shared via `AbstractPersistenceIntegrationTest`:

- Runs real Flyway migrations
- Validates JPA entity mappings
- Tests repository query methods
- Verifies database constraints

## Contract Tests

AI structured output mapping tested with JSON fixtures:

```
src/test/resources/fixtures/ai/
├── intent-rock-80s.json
├── intent-jazz-chill.json
└── intent-refinement-remove-slow.json
```

Golden-file tests compare mapper output against expected domain objects.

## Running Tests

```bash
# All unit tests (fast, no Docker)
mvn test

# Integration tests (requires Docker)
mvn verify -Pintegration

# Single test class
mvn test -Dtest=PlaylistTest

# With coverage report
mvn test jacoco:report
```

## Test Profile

`application-test.yml` configures:
- H2 in-memory database for context load tests
- Flyway disabled (JPA create-drop for unit tests)
- Test API keys for Spring AI auto-configuration
