# 13 — Resilience: retries, rate limits, circuit breakers

**Prerequisites:** [00-GLOSSARY.md](00-GLOSSARY.md) (circuit breaker), ADR-006.

---

## Why this exists

Spotify and AI providers fail in different ways:

| Failure | Typical cause |
|---------|----------------|
| Slow / 5xx | Their outage |
| 429 Too Many Requests | Rate limit |
| 401 | Expired access token |
| AI timeout / errors | Provider overload or bad key |

If your app keeps hammering a dying dependency, you amplify the outage (**cascading failure**) and exhaust your own threads/connections.

---

## What is a circuit breaker?

Analogy: an electrical breaker trips after overload.

States (conceptually):

1. **Closed** — calls flow normally  
2. **Open** — after too many failures, calls fail fast (or go to fallback) without hitting the network  
3. **Half-open** — trial calls to see if the dependency recovered  

Library used: **Resilience4j**, configured in `application.yml`, separate instances for Spotify vs OpenAI/Groq.

---

## 429 is special

Spotify returns **429** with a `Retry-After` header.

**Chosen:** `SpotifyRateLimitInterceptor` waits according to that header (plus a small buffer).

**Rejected:** Blind Resilience4j retry that immediately re-hits search and worsens the ban.

---

## Fallback philosophy

When AI planning is unavailable:

- still try to serve the user if possible  
- use **deterministic** search from `PlaylistIntent` via the same search tool  
- then Java selection / create  

Fallbacks must **not** weaken security (same candidate rules, same auth).

ADR-006 warns: poorly designed fallbacks that “always return something fake” can hide outages — ours are intentional, tested paths.

---

## Transactions note (related resilience)

Do **not** wrap the whole generate use case in `@Transactional` spanning AI + Spotify HTTP. That holds DB connections open during slow I/O and hurts the pool under load. Transactions cover **local persistence** only.

---

## Interview answer

> “We use Resilience4j circuit breakers per dependency. Spotify 429 is handled with Retry-After, not blind retry. When the AI breaker opens, we fall back to deterministic search and Java composition without bypassing auth or candidate trust.”

---

## Where to look

- `application.yml` resilience sections  
- `SpotifyRateLimitInterceptor` (or similarly named)  
- Planner/selection adapters’ fallback behavior  
- ADR-006  
