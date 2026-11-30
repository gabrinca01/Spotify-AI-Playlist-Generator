# 16 — Configuration and feature flags

**Prerequisites:** [01-hexagonal-architecture.md](01-hexagonal-architecture.md), [02-three-ai-ports.md](02-three-ai-ports.md).

---

## What is configuration?

Values that change **between environments** without rewriting Java:

- API base URLs  
- timeouts / max tool iterations  
- OAuth client id (from env)  
- which prompt version to load  
- feature on/off switches  

Primary file: `src/main/resources/application.yml`  
Overrides: `application-local.yml`, `application-test.yml`, environment variables, `.env` (via dotenv support).

---

## AiProperties (infrastructure-only)

A `@ConfigurationProperties` class bound to `app.ai.*` (prompt version, tool limits, …).

**Chosen:** Only AI **adapters** and infra config read `AiProperties`.

**Rejected:** `GeneratePlaylistService` injecting `AiProperties`.

Why? The use case should express **ports** (`AiPlannerPort` already encapsulates limits inside the adapter). Application code staying free of YAML shape keeps hexagonal purity and simplifies testing.

---

## Feature flags

Product toggles such as:

- `ai-refinement-enabled`  
- `conversational-history-enabled`  

### FeatureFlagsPort

Application depends on this port: `isRefinementEnabled()` style methods.

### FeatureFlagsAdapter

Infrastructure binds `FeatureFlagProperties` from YAML and implements the port.

**Why the indirection?** Same DIP story as Spotify: use cases shouldn’t know `@ConfigurationProperties`. You can fake flags in tests.

---

## Secrets

Never commit:

- Spotify client secret  
- AI API keys  
- token encryption keys  

Use `.env.example` as a template; real values in `.env` / CI secrets.

---

## Profiles

Spring **profiles** activate different beans/config (`local`, `test`, `oauth`, …).

Example idea: an OAuth-only slice can exclude heavy AI/playlist beans so auth can be tested/run with less surface (`@FullApplicationOnly` / `!oauth` patterns — see shared config).

---

## Interview answer

> “Timeouts and prompt versions live in AiProperties consumed by adapters. Feature flags cross into use cases only through FeatureFlagsPort. Secrets stay in environment variables. That keeps application code free of Spring Boot property classes.”

---

## Where to look

- `src/main/resources/application.yml`
- `infrastructure/config/properties/AiProperties.java`
- `application/port/out/FeatureFlagsPort.java`
- `infrastructure/config/FeatureFlagsAdapter.java`
- `.env.example`
