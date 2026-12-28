# Preference retrieval — production readiness (Milestone 6 / 6.1)

This document describes the production-readiness work for semantic preference retrieval. It does **not** enable Milestone 5 experimental abstention thresholds as production defaults, and it does **not** integrate retrieval into Spotify playlist generation.

Milestone 6.1 verified the existing implementation against live local infrastructure. Measured numbers live in `preference-retrieval-benchmark.md`.

## Audit summary (before Milestone 6)

| Area | State before M6 |
|---|---|
| Production path | Embed query → pgvector exact search → optional cosine cutoff |
| Reranker | Evaluation / llama.cpp only; not injected into search service |
| Empty results | Empty list conflated “no matches” with success; infrastructure failures threw |
| Transactions | No `@Transactional` on search; JdbcTemplate search did not hold a TX across embed HTTP |
| Timeouts | RestClient connect/read timeouts on Ollama and llama.cpp adapters |
| Retries / CB | Resilience4j used for Spotify/OpenAI chat; not for preference providers |
| Metrics | Indexing/feedback only; no retrieval outcome or stage latency metrics |
| Strategy versioning | Absent |

## Architecture after Milestone 6

```
CurrentUserPort
        │
SearchPreferenceMemoriesUseCase.retrieve()
        │
        ├─ PreferenceEmbeddingPort          (Ollama / OpenAI adapter; CB + bounded transient retry)
        ├─ PreferenceMemorySearchPort       (pgvector; user-scoped SQL)
        ├─ Optional PreferenceMemoryRerankerPort  (only if experimental strategy)
        └─ PreferenceRetrievalResult
              FOUND | NO_RELEVANT_PREFERENCES | RETRIEVAL_UNAVAILABLE
```

HTTP `search()` still returns a list for the existing endpoint. Unavailable outcomes become `RetrievalUnavailableException` (503). Downstream application services should prefer `retrieve()`.

Flow guarantee: embed → DB search → (release DB work) → optional rerank → acceptance → typed result. No DB transaction spans provider HTTP.

## Strategy versioning

| Strategy id | Default? | Behaviour |
|---|---|---|
| `embedding-only-v1` | **Yes** | Embedding retrieval + optional `max-cosine-distance` |
| `embedding-reranker-abstention-v1` | No | Requires `rerank.enabled=true` and **explicit** `max-distance-for-abstention` + `min-rerank-score` |

Milestone 5 synthetic thresholds are **not** written into `application.yml`. Selecting the experimental strategy without those properties fails startup.

Fallback policy:

- `NONE` (default): reranker failure → `RETRIEVAL_UNAVAILABLE`
- `EMBEDDING_ONLY`: only valid for the experimental strategy; continues with embedding-only acceptance rules

## Configuration (safe defaults)

```yaml
app.preferences.retrieval.strategy: embedding-only-v1
app.preferences.retrieval.overall-timeout: 20s
app.preferences.retrieval.fallback-policy: NONE
app.preferences.retrieval.max-cosine-distance:   # blank
app.preferences.retrieval.max-distance-for-abstention:  # blank on purpose
app.preferences.retrieval.min-rerank-score:            # blank on purpose
app.preferences.rerank.enabled: false
```

Model changes (embedding model/dimensions, reranker model/quantization, candidate limit, distance metric, thresholds) invalidate prior evaluation. Recalibrate and re-evaluate; do not reuse thresholds across models.

## Observability

Micrometer (low-cardinality tags only: strategy id, status, stage):

- `preference.retrieval.total{strategy,status}`
- `preference.retrieval.duration{strategy}`
- `preference.embedding.*` / `preference.vector_search.*` / `preference.rerank.*`
- `preference.retrieval.fallback` / `preference.retrieval.timeouts{stage}`

Health: `preferenceRetrieval` actuator indicator reports configuration state without calling Ollama or llama.cpp.

Logs include strategy, user id, candidate/accepted counts, status, and latency. They never include query text, preference content, embeddings, or tokens.

## Performance benchmarks (opt-in)

```bash
PREFERENCE_RETRIEVAL_BENCHMARK_ENABLED=true
PREFERENCE_EMBEDDING_PROVIDER=ollama
PREFERENCE_RERANK_ENABLED=true   # optional
mvn -Pretrieval-benchmark test-compile exec:java
```

Reports:

- `target/eval-reports/preference-retrieval-benchmark.json`
- `target/eval-reports/preference-retrieval-benchmark.md`
- copied/reviewed under `docs/user-preferences/` when a live run is available

Ordinary `mvn test` never starts Ollama or llama.cpp.

## Milestone 6.1 operational verification

Live verification ran on 2026-12-20 against Ollama 0.40.22 (`bge-m3`, 1024 dimensions), llama.cpp `bge-reranker-v2-m3` Q4_K_M on `127.0.0.1:11435`, and PostgreSQL 16.16 with pgvector. Java adapter probes accepted a 1024-dimension embedding. The Java reranker adapter mapped valid indices and scores; the more relevant candidate scored higher. Scores remain raw logits.

### Defects found and fixed during verification

| Severity | Defect | Fix |
|---|---|---|
| High | Overall retrieval timeout was checked only before a stage, so a slow embed or search could finish after the deadline and still return `FOUND`. | `SearchPreferenceMemoriesService` now bounds each in-flight stage to the remaining deadline and re-checks the deadline afterwards. Regression tests cover slow embedding and slow vector search. |
| High | Retrieval could be enabled while the Ollama embedding client stayed off, because `PreferenceEmbeddingClientEnvironmentPostProcessor` was registered under the unused Boot 3 path and did not resolve env flags before YAML bind. Live health then reported `retrieval_enabled_without_embedding`. | Registered the processor in `META-INF/spring.factories`, resolved `PREFERENCE_RETRIEVAL_ENABLED` / `PREFERENCE_INDEXING_ENABLED`, and anchored the override above Boot 3 `application.yml` sources. |
| High | Spring could not construct `OllamaPreferenceEmbeddingAdapter` when extra test constructors existed, because the `PreferenceProperties` constructor was not marked `@Autowired`. | Marked the Spring constructor. |
| Medium | An OPEN circuit breaker threw `CallNotPermittedException` from the Resilience4j aspect before adapter translation, so the outcome was not the configured provider-unavailable code. | Added `@CircuitBreaker` fallback methods on the Ollama and llama.cpp adapters. |
| Low | The HALF_OPEN circuit-breaker unit test polled `getState()` while Resilience4j stays OPEN until a permitted call. | The test now waits until a call is permitted, then asserts HALF_OPEN / CLOSED. |

No production retrieval defaults were changed. The experimental reranker remains disabled by default. Milestone 5 thresholds remain unset.

### Live resilience results

| Scenario | Observed result |
|---|---|
| Happy path | `FOUND`, about 280–414 ms on the Compose database |
| Overall timeout 50 ms | `RETRIEVAL_UNAVAILABLE` / `OVERALL_TIMEOUT` in 61 ms |
| Ollama stopped | `RETRIEVAL_UNAVAILABLE` / `PROVIDER_UNAVAILABLE` after bounded retries; never `NO_RELEVANT_PREFERENCES` |
| Embedding circuit breaker | OPEN after 10 failures; OPEN calls rejected in 1–2 ms; after restore, HALF_OPEN then CLOSED and `FOUND` |
| llama.cpp stopped, fallback `NONE` | `RETRIEVAL_UNAVAILABLE` / `PROVIDER_UNAVAILABLE` in 313 ms; recovery `FOUND` |
| llama.cpp stopped, fallback `EMBEDDING_ONLY` | `FOUND`; `preference.retrieval.fallback` recorded |
| Rerank circuit breaker | OPEN after 8 failures; recovery `FOUND` and CLOSED. HALF_OPEN was not printed because the rerank breaker permits one probe and closes on success. |
| PostgreSQL stopped after the context was up | Request returned in 20007 ms as `RETRIEVAL_UNAVAILABLE` / `OVERALL_TIMEOUT`. Hikari logged closed connections. Recovery after restart returned `FOUND`. |
| Retrieval disabled | `RETRIEVAL_UNAVAILABLE` / `RETRIEVAL_UNAVAILABLE` in 1 ms, with no embedding call |

Database unavailability is bounded by the 20 s overall timeout. Hikari's default connection timeout is 30 s, so the typed code is `OVERALL_TIMEOUT` rather than `DATABASE_UNAVAILABLE` when the pool waits for a new connection. The caller does not hang indefinitely, and the outcome is not an empty success.

Disabled retrieval currently uses the same typed status as an operational failure. The distinction is the failure code `RETRIEVAL_UNAVAILABLE` versus `PROVIDER_UNAVAILABLE` / `OVERALL_TIMEOUT`. HTTP maps both to 503. That is acceptable for a disabled optional feature: callers must not treat the result as `NO_RELEVANT_PREFERENCES`. The typed status is coarser than the operational meaning; this is a documented semantic limitation, not a correctness bug that returns empty matches.

### Observability findings

Verified meters include retrieval totals and duration, embedding, vector search, rerank, fallback, timeouts, and Resilience4j circuit-breaker state. Labels are bounded to strategy, status, and stage. Health `preferenceRetrieval` reports configuration readiness and does not call Ollama or llama.cpp.

Remaining limitations:

- `/actuator/metrics` and `/actuator/prometheus` require authentication. Unauthenticated requests redirect or return the Spotify login page.
- There is no dedicated preference retry counter. Resilience4j exposes `resilience4j.retry.calls`.
- When a database call exceeds the overall deadline, the timeout meter records `stage=overall`. The vector-search failure counter may not increment because the stage was still in flight.
- Application logs include `userId`. They do not include query text, preference content, embeddings, or tokens. Metric labels do not include user IDs.
- Health is configuration readiness, not a live provider probe. A stopped Ollama or llama.cpp process does not by itself mark `preferenceRetrieval` down.
- The OpenAI embedding adapter still has no Resilience4j circuit breaker or bounded retry. The verified local path is Ollama.
- The benchmark CLI constructs adapters directly and therefore does not exercise Spring circuit breakers.

### Regression

`mvn clean test` after clearing live preference environment flags: **401 tests, 0 failures, 0 errors, 0 skipped**. The live benchmark CLI remains gated and is not part of the ordinary suite. `GeneratePlaylistService` still has no preference-retrieval integration.

## Readiness verdict

**Embedding-only (`embedding-only-v1`): READY WITH LIMITATIONS.** Opt-in production use is reasonable for low-concurrency interactive retrieval on this class of machine, behind `PREFERENCE_RETRIEVAL_ENABLED=true`. Sequential and concurrency-1 p95 stayed under the provisional 500 ms target. Concurrency 5 and 10 missed that target because Ollama embedding latency grew under load. Error rate stayed 0. Production enablement is recommended only as an opt-in feature for that low-concurrency workload. These measurements do not justify a production concurrency limit or an SLA.

**Experimental reranker (`embedding-reranker-abstention-v1`): READY FOR EXPERIMENTATION.** The live ranking-cost path worked, recovered from outages, and met the provisional 2000 ms p95 target at concurrency 1. It missed that target at concurrency 5 and 10 because llama.cpp became the bottleneck. Production enablement is not recommended. The reranker stays disabled by default, and Milestone 5 combined abstention thresholds remain experimental until validated on larger, non-synthetic evidence and operator-reviewed configuration.
