# Spotify AI Playlist Generator

Production-grade backend application that generates Spotify playlists from natural language using AI intent extraction.

Built to demonstrate **Hexagonal Architecture**, **Domain-Driven Design**, and **enterprise Java practices** — not just AI integration.

## Features

- Spotify OAuth2 authentication
- Natural language → structured playlist intent (OpenAI)
- Automated Spotify playlist creation and refinement
- Conversational playlist updates
- Generation history and audit trail
- Observability (Micrometer, Actuator, Prometheus)
- API versioning (`/api/v1`)

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Runtime | Java 21 |
| Framework | Spring Boot 3.3 |
| Security | Spring Security + OAuth2 Client |
| AI | Spring AI (OpenAI) |
| Database | PostgreSQL 16 + Flyway |
| Mapping | MapStruct |
| Testing | JUnit 5, Mockito, Testcontainers |
| API Docs | OpenAPI / Swagger |
| Observability | Micrometer, Actuator, Brave Tracing |
| Resilience | Resilience4j (circuit breaker, retry) |
| Container | Docker, Docker Compose |

## Architecture

```
┌─────────────────────────────────────────────────────────┐
│                    Infrastructure                        │
│  ┌─────────┐  ┌─────────┐  ┌──────────┐  ┌─────────┐ │
│  │  REST   │  │ Spotify │  │  OpenAI  │  │   JPA   │ │
│  │Controllers│ │ Adapter │  │ Adapter  │  │ Adapter │ │
│  └────┬────┘  └────┬────┘  └────┬─────┘  └────┬────┘ │
│       │            │             │              │       │
│  ═════╪════════════╪═════════════╪══════════════╪═════  │
│       │         Outbound Ports (interfaces)      │       │
└───────┼────────────┼─────────────┼──────────────┼───────┘
        │            │             │              │
┌───────┼────────────┼─────────────┼──────────────┼───────┐
│       ▼         Application Layer                 ▼       │
│  ┌─────────┐  Use Cases / Application Services          │
│  │ Generate│  Refine │  GetHistory                      │
│  └────┬────┘                                          │
│  ═════╪══════════════════════════════════════════════    │
│       │         Inbound Ports (interfaces)              │
└───────┼─────────────────────────────────────────────────┘
        │
┌───────▼─────────────────────────────────────────────────┐
│                    Domain Layer                            │
│  User │ Playlist │ Track │ PlaylistIntent │ Events        │
│  Domain Services │ Value Objects │ Business Rules          │
└───────────────────────────────────────────────────────────┘
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for full documentation.

**New to the architecture vocabulary?** Start with the beginner learning path:

- [docs/concepts/README.md](docs/concepts/README.md) — glossary + one article per design decision (ports, adapters, ArchUnit, tool calling, validation, …)

**AI evaluation (intent extraction):**

- Offline (CI-safe): included in `./mvnw test`
- Live (explicit, paid LLM, no Spotify): `./mvnw -Plive-eval exec:java`
- Docs: [docs/evaluation/README.md](docs/evaluation/README.md)

## Quick Start

### Prerequisites

- Java 21+
- Maven 3.9+
- Docker & Docker Compose
- Spotify Developer App ([dashboard](https://developer.spotify.com/dashboard))
- OpenAI API key
- Node.js 20+ (only if you build or test the personal testing console)

### Setup

```bash
# Clone and configure
cp .env.example .env
# Edit .env with your credentials

# Start PostgreSQL
docker compose up postgres -d

# Optional: build the testing console into Spring static resources
cd frontend && npm install && npm run build && cd ..

# Run application
mvn spring-boot:run
```

Then open http://127.0.0.1:8080 and sign in with Spotify. See [docs/frontend/TESTING-CONSOLE.md](docs/frontend/TESTING-CONSOLE.md).

### API Documentation

Once running, visit:
- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI spec: http://localhost:8080/api-docs

## Project Structure

```
src/main/java/com/gabriele/spotifyai/
├── domain/           # Business logic, aggregates, value objects, events
├── application/      # Use cases, ports, application services, DTOs
├── infrastructure/   # Adapters, config, security, web, persistence
└── shared/           # Cross-cutting: exceptions, logging utilities
```

## Testing

```bash
# Standard suite — no real Spotify/OpenAI credentials; no local Postgres required
mvn test
```

- Unit and MockWebServer tests run without Docker.
- PostgreSQL Testcontainers ITs run when Docker is available; they are skipped otherwise.
- OpenAI/Groq and Spotify live APIs are never called by the automated suite.

See [docs/TESTING.md](docs/TESTING.md) for the full strategy.

## Documentation

| Document | Description |
|----------|-------------|
| [Architecture](docs/ARCHITECTURE.md) | Layer responsibilities, dependency direction |
| [Spotify API](docs/SPOTIFY_API.md) | OAuth, endpoints, rate limits, ToS compliance |
| [Logging](docs/LOGGING.md) | Logging strategy and correlation IDs |
| [Testing](docs/TESTING.md) | Testing strategy and conventions |
| [Contributing](CONTRIBUTING.md) | Development guidelines |
| [Deployment](docs/DEPLOYMENT.md) | Deployment guide |
| [Testing console](docs/frontend/TESTING-CONSOLE.md) | Personal frontend for manual evaluation |
| [External catalog search proposal](docs/playlist-generation/EXTERNAL-CATALOG-SEARCH-PROPOSAL.md) | Draft option: discover on Discogs/MusicBrainz, write playlists on Spotify |

## License

MIT
