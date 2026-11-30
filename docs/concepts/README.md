# Learning the architecture (from zero)

This folder explains the Spotify AI Playlist Generator **as if you have never heard** terms like *domain*, *port*, *adapter*, or *ArchUnit*.

It is meant for **hiring interviews** and for **owning the design** yourself — not as a substitute for reading code, but as a map before you open the IDE.

## How to read this

1. Start with **[00-GLOSSARY.md](00-GLOSSARY.md)** — vocabulary for everything else.
2. Then read **01 → 16** in order. Each file:
   - defines every technical word it uses
   - explains what we **chose** and what we **rejected**
   - points at **real classes** in this repository
3. After that, re-read [ARCHITECTURE.md](../ARCHITECTURE.md) — it should suddenly make sense.

Suggested pace: one file per sitting, then open the linked Java files and skim them.

## Index

| # | File | One-sentence topic |
|---|------|--------------------|
| 0 | [GLOSSARY](00-GLOSSARY.md) | Every term used across these docs |
| 1 | [Hexagonal architecture](01-hexagonal-architecture.md) | Layers, ports, adapters, ArchUnit |
| 2 | [Three AI ports](02-three-ai-ports.md) | Why intent, planning, and selection are separate |
| 3 | [PlaylistIntent vs search](03-playlist-intent-and-search-criteria.md) | One user request vs one Spotify lookup |
| 4 | [AI tool calling](04-ai-tool-calling.md) | Allow-listed tools, dispatcher, bounds |
| 5 | [No raw Spotify URLs](05-no-raw-spotify-urls.md) | Semantic fields → Java builds HTTP |
| 6 | [Tool execution context](06-tool-execution-context.md) | Session candidates, playlist id, tokens |
| 7 | [Candidate selection](07-candidate-selection-not-a-tool.md) | Ranking is not a Spotify side-effect |
| 8 | [Java validation](08-java-validation-authority.md) | Prompts guide; code enforces |
| 9 | [Orchestration paths](09-orchestration-paths-and-fallback.md) | Tools vs select vs round-robin |
| 10 | [Structured outputs](10-structured-outputs-and-prompts.md) | JSON schemas, versioned prompts |
| 11 | [Spotify ports split](11-spotify-client-vs-credentials-ports.md) | Catalog HTTP vs token lifecycle |
| 12 | [OAuth & security](12-oauth-and-security-boundary.md) | Login, principal, scopes, CSRF |
| 13 | [Resilience](13-resilience-and-circuit-breakers.md) | Circuit breakers, 429, retries |
| 14 | [Persistence](14-persistence-flyway-jpa.md) | PostgreSQL, Flyway, JPA vs domain |
| 15 | [Testing strategy](15-testing-strategy.md) | Unit, MockWebServer, Testcontainers, ArchUnit |
| 16 | [Config & flags](16-configuration-and-feature-flags.md) | `application.yml`, AiProperties, feature flags |

## Formal decisions (ADRs)

Short “we decided X because Y” records live in [docs/adr/README.md](../adr/README.md).  
These concept docs are the **tutorial**; ADRs are the **executive summary**.
