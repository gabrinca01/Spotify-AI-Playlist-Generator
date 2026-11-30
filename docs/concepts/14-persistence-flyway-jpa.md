# 14 — Persistence: PostgreSQL, Flyway, and JPA vs domain

**Prerequisites:** [01-hexagonal-architecture.md](01-hexagonal-architecture.md), ADR-003.

---

## What we store

Roughly:

| Data | Why durable? |
|------|----------------|
| Users + encrypted OAuth tokens | Login session across restarts |
| Generation requests / history | User history features |
| Audit log | Compliance / debugging with correlation ids |

Spotify **catalog** tracks are not meant to be a long-lived mirror (Developer Terms: avoid prolonged caching of catalog). Playlists live primarily on Spotify; we persist what *our* product needs.

---

## Vocabulary

### PostgreSQL

Relational database. Chosen as a production-grade default (ADR-003).

### Flyway

Runs versioned SQL files in order:

```text
V1__initial_schema.sql
V2__...
```

Schema changes are **code-reviewed history**, not “Hibernate guessed the tables.”

### JPA / Hibernate

Maps Java **entity classes** to tables. In this project those entities live under **infrastructure** persistence adapters — **not** on domain `Playlist` / `User` types.

### Repository port

Application defines `UserRepositoryPort` (etc.). Infrastructure implements with JPA or, in tests, in-memory fakes (`InMemoryUserRepositoryAdapter`).

---

## Why domain is persistence-agnostic

If `domain.playlist.Playlist` had `@Entity` and `@Column`:

- domain tests need Hibernate  
- swapping storage is painful  
- DB concerns leak into business language  

Instead:

```text
HTTP/use case
  → domain User / Playlist
  → port save/load
  → JPA entity ↔ mapper ↔ domain
```

Mappers (sometimes MapStruct) convert between shapes.

---

## ddl-auto: validate

Spring setting that means: Hibernate checks entities match the DB but **does not** create schema. Flyway must run first. Prevents “it worked on my machine because Hibernate created random tables.”

---

## Testcontainers

Integration tests can start real Postgres in Docker. If Docker is absent, those tests may skip — unit/MockWebServer suites still run. See [15](15-testing-strategy.md).

---

## Interview answer

> “PostgreSQL plus Flyway gives versioned schema. JPA stays in infrastructure; domain models stay clean. Repositories are ports so tests can use in-memory adapters. We don’t treat Spotify’s catalog as our database of record.”

---

## Where to look

- `src/main/resources/db/migration/`
- `infrastructure/adapter/persistence/`
- `docs/ARCHITECTURE.md` → Database Design
- ADR-003
