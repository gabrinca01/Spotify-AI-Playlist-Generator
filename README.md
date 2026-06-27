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

## Quick Start

### Prerequisites

- Java 21+
- Maven 3.9+
- Docker & Docker Compose
- Spotify Developer App ([dashboard](https://developer.spotify.com/dashboard))
- OpenAI API key

### Setup

```bash
# Clone and configure
cp .env.example .env
# Edit .env with your credentials

# Start PostgreSQL
docker compose up postgres -d

# Run application
mvn spring-boot:run
```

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
# Unit tests
mvn test

# Integration tests (requires Docker for Testcontainers)
mvn verify
```

See [docs/TESTING.md](docs/TESTING.md) for testing philosophy and conventions.

## Documentation

| Document | Description |
|----------|-------------|
| [Architecture](docs/ARCHITECTURE.md) | Layer responsibilities, dependency direction |
| [Spotify API](docs/SPOTIFY_API.md) | OAuth, endpoints, rate limits, ToS compliance |
| [Logging](docs/LOGGING.md) | Logging strategy and correlation IDs |
| [Testing](docs/TESTING.md) | Testing strategy and conventions |
| [Contributing](CONTRIBUTING.md) | Development guidelines |
| [Deployment](docs/DEPLOYMENT.md) | Deployment guide |

## License

MIT
