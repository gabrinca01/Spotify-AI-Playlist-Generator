# Contributing

## Development Setup

1. Fork and clone the repository
2. Copy `.env.example` to `.env` and configure credentials
3. Start PostgreSQL: `docker compose up postgres -d`
4. Run: `mvn spring-boot:run`

## Code Standards

### Architecture Rules

- **Domain layer** must have zero framework imports
- **Application layer** defines ports; infrastructure implements them
- **No God classes** — single responsibility per class
- **No utility dumping grounds** — place code in the appropriate layer/package

### Code Style

- Java 21 features encouraged (records, pattern matching, virtual threads ready)
- Lombok for boilerplate reduction (`@Builder`, `@Getter`, `@RequiredArgsConstructor`)
- MapStruct for layer mapping (never manual field copying)
- JavaDoc on every public class and method

### Naming

| Type | Convention | Example |
|------|-----------|---------|
| Use case interface | `{Verb}{Noun}UseCase` | `GeneratePlaylistUseCase` |
| Use case impl | `{Verb}{Noun}Service` | `GeneratePlaylistService` |
| Outbound port | `{System}ClientPort` | `SpotifyClientPort` |
| Adapter | `{System}Adapter` | `SpotifyAdapter` |
| Domain aggregate | Business noun | `Playlist`, `User` |
| Value object | Descriptive noun | `YearRange`, `OAuthToken` |
| Command DTO | `{Verb}{Noun}Command` | `GeneratePlaylistCommand` |

## Pull Request Process

1. Create a feature branch from `main`
2. Write tests for new behavior
3. Ensure `mvn verify` passes
4. Update documentation if architecture changes
5. Add ADR for significant architectural decisions

## Commit Messages

```
type(scope): concise description

feat(playlist): add conversational refinement use case
fix(spotify): handle 429 rate limit with Retry-After
docs(architecture): add ADR for structured AI outputs
test(domain): add Playlist aggregate unit tests
```

Types: `feat`, `fix`, `docs`, `test`, `refactor`, `chore`

## Adding a New Feature

1. Start in **domain** — model the business concept
2. Define **inbound port** (use case interface)
3. Define **outbound ports** if external systems involved
4. Implement **application service**
5. Implement **infrastructure adapters**
6. Add **REST controller** with OpenAPI annotations
7. Write **tests** at each layer
8. Update **Flyway migration** if schema changes
