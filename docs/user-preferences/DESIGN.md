# User Preference Memory & Personalized RAG — Design (Phase 1)

> **Status: APPROVED.** Phase 2 implemented (see §14). Phases 3–5 and 7 pending. Phase 6 is blocked (see §13).

## 1. Decisions recap

| # | Decision |
|---|----------|
| Q1 | Chat stays on Groq. Embeddings use OpenAI `text-embedding-3-small`, configured independently with `OPENAI_EMBEDDING_API_KEY`, behind an application port |
| Q2 | `pgvector/pgvector:pg16` for Docker Compose and Testcontainers; `CREATE EXTENSION vector` through Flyway; no Spring AI schema initialization |
| Q3 | Onboarding submit = explicit confirmation. Feedback-derived suggestions stay `PENDING` until confirmed. Rejected suggestions are never indexed |
| Q4 | Personalization enters **intent extraction only**, via an explicit `PersonalizedContext` |
| Q5 | Custom `preference_memory_embeddings` table; Spring AI is used only to *generate* embeddings |
| Q6 | **Blocker:** personalization is not wired into `GeneratePlaylistService` until the Spotify-metadata → LLM issue is resolved |
| Q7 | Backend REST APIs only |

### What changed versus the Phase 0 proposal

- `PreferenceVectorStorePort` and `PreferenceMemoryRetrieverPort` merge into one `PreferenceMemoryIndexPort` (store / delete / search). There's only one implementation (custom SQL), so two ports would be an abstraction without a second reason to exist.
- No Spring AI `VectorStore` / `PgVectorStore` dependency. Only the OpenAI embedding model is used.
- Embedding rows record `embedding_model` and `dimensions` (model versioning).
- Phase 6 (wiring into generation) is gated on the compliance decision in §13.

## 2. Verified compatibility facts

| Fact | Evidence |
|------|----------|
| Spring AI `1.0.0-M4` ships `OpenAiEmbeddingModel` with `call(EmbeddingRequest)` and `OpenAiEmbeddingOptions.builder()` | `javap` on the local `spring-ai-openai-1.0.0-M4.jar` |
| The existing starter **already auto-creates** an `OpenAiEmbeddingModel` bean (`spring.ai.openai.embedding.enabled`, default `true`) | `OpenAiAutoConfiguration` in `spring-ai-spring-boot-autoconfigure` M4 |
| `OpenAiEmbeddingProperties` supports its own `base-url` and `api-key` that override the shared `spring.ai.openai.*` (Groq) values | Same class: `setBaseUrl`, `setApiKey` |
| `text-embedding-3-small` returns **1536** dimensions by default; `dimensions` can be lowered | OpenAI embeddings API reference |
| `pgvector/pgvector:pg16` is a supported tag (pgvector 0.8.x) | pgvector README |

**Consequence (important):** today, an unused embedding bean exists that points at **Groq** with the **Groq key**. The design overrides it explicitly:

```yaml
spring:
  ai:
    openai:
      embedding:
        base-url: https://api.openai.com
        api-key: ${OPENAI_EMBEDDING_API_KEY:}
        options:
          model: text-embedding-3-small
          dimensions: 1536
```

No new Maven dependency is needed for embeddings. pgvector access uses `JdbcTemplate` with `?::vector` literals, so no pgvector Java library is required either.

## 3. Package layout

```text
domain/preference/
  StructuredPreferences          record: genres, decades, moods, energy, instrumental, explicitContent
  UserPreferenceProfile          userId + StructuredPreferences + timestamps (one per user)
  PreferenceMemory               aggregate: free-text memory + lifecycle transitions
  PreferenceMemoryId             value object
  PreferenceOrigin               ONBOARDING | EXPLICIT_FEEDBACK
  ConfirmationStatus             PENDING | CONFIRMED | REJECTED
  IndexingStatus                 NOT_INDEXED | INDEXED | FAILED
  EnergyLevel / InstrumentalPreference / ExplicitContentPreference   enums

application/port/out/
  UserPreferenceProfileRepositoryPort
  PreferenceMemoryRepositoryPort
  PreferenceEmbeddingPort        embed(text) → EmbeddingVector
  PreferenceMemoryIndexPort      upsert / delete / searchSimilar (always userId-scoped)
  PreferenceObservabilityPort    metrics without Micrometer in application

application/service/
  ManagePreferenceProfileService     onboarding + structured CRUD
  PreferenceFeedbackService          feedback → pending suggestion; confirm/reject
  PreferenceMemoryService            edit / delete / delete-all
  PreferenceIndexingService          embed + index + failure + retry
  PreferenceMemoryRetrievalService   standalone RAG retrieval (Phase 5)
  PersonalizedContextBuilder         builds PersonalizedContext (Phase 6, blocked)

infrastructure/
  adapter/persistence/   PreferenceProfileEntity, PreferenceMemoryEntity, JPA repositories + adapters
  adapter/ai/            SpringAiPreferenceEmbeddingAdapter (OpenAiEmbeddingModel)
  adapter/vector/        PgVectorPreferenceMemoryIndexAdapter (JdbcTemplate, custom SQL)
  web/controller/        UserPreferencesController
  web/dto/request|response/  preference request/response DTOs
  config/properties/     PreferenceProperties (app.preferences.*)
```

`EmbeddingVector` is a small application-level value (`float[]` + `model` + `dimensions`). The domain never sees vectors.

## 4. Domain model

### Structured preferences (relational)

| Field | Type | Validation |
|-------|------|------------|
| `preferredGenres` | list of strings | ≤ 10 items, each 1–40 chars, trimmed and lowercased, deduplicated |
| `preferredDecades` | list of ints | ≤ 8 items, multiples of 10, 1950–2020 |
| `preferredMoods` | list of strings | ≤ 10 items, each 1–40 chars |
| `energy` | `LOW` \| `MEDIUM` \| `HIGH` \| null | enum |
| `instrumental` | `PREFER` \| `NEUTRAL` \| `AVOID` \| null | enum |
| `explicitContent` | `ALLOW` \| `AVOID` \| null | enum |

Open-ended statements such as "avoid slow ballads" become **free-text memories**, not boolean columns. Otherwise the schema grows one flag per sentence.

### `PreferenceMemory` (canonical free text)

```text
id, userId, content (1–500 chars), origin,
confirmationStatus, indexingStatus, indexingAttempts, lastIndexingError (classification only, no text),
createdAt, updatedAt, confirmedAt
```

Transitions (enforced in the aggregate):

```text
createConfirmed(onboarding)   → CONFIRMED / NOT_INDEXED
createSuggestion(feedback)    → PENDING   / NOT_INDEXED
confirm()        PENDING → CONFIRMED          (else error)
reject()         PENDING → REJECTED           (never indexable)
edit(text)       CONFIRMED only; sets NOT_INDEXED
markIndexed()    CONFIRMED only
markIndexFailed(classification)  CONFIRMED only; attempts++
```

## 5. Database migrations (drafts)

`V3__user_preference_profiles.sql` (Phase 2):

```sql
CREATE TABLE user_preference_profiles (
    user_id            UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    preferred_genres   JSONB NOT NULL DEFAULT '[]',
    preferred_decades  JSONB NOT NULL DEFAULT '[]',
    preferred_moods    JSONB NOT NULL DEFAULT '[]',
    energy             VARCHAR(16),
    instrumental       VARCHAR(16),
    explicit_content   VARCHAR(16),
    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL
);
```

The primary key on `user_id` makes duplicate profiles impossible at the database level.

`V4__preference_memories.sql` (Phase 3):

```sql
CREATE TABLE preference_memories (
    id                   UUID PRIMARY KEY,
    user_id              UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content              TEXT NOT NULL CHECK (char_length(content) BETWEEN 1 AND 500),
    origin               VARCHAR(32) NOT NULL,
    confirmation_status  VARCHAR(16) NOT NULL,
    indexing_status      VARCHAR(16) NOT NULL,
    indexing_attempts    INT NOT NULL DEFAULT 0,
    last_indexing_error  VARCHAR(64),
    created_at           TIMESTAMPTZ NOT NULL,
    updated_at           TIMESTAMPTZ NOT NULL,
    confirmed_at         TIMESTAMPTZ
);
CREATE INDEX idx_pref_mem_user_status ON preference_memories (user_id, confirmation_status);
```

`V5__preference_memory_embeddings.sql` (Phase 4):

```sql
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE preference_memory_embeddings (
    memory_id        UUID PRIMARY KEY REFERENCES preference_memories(id) ON DELETE CASCADE,
    user_id          UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    embedding_model  VARCHAR(64) NOT NULL,
    dimensions       INT NOT NULL,
    embedding        vector(1536) NOT NULL,
    content_hash     CHAR(64) NOT NULL,
    indexed_at       TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_pref_emb_user_model ON preference_memory_embeddings (user_id, embedding_model);
```

Why each choice:

- `memory_id` as the primary key → **one vector per memory**. Retry and edit use `INSERT … ON CONFLICT (memory_id) DO UPDATE`, so duplicates are impossible.
- `ON DELETE CASCADE` from memories → deleting a memory cannot leave an orphaned vector.
- `content_hash` (SHA-256 of normalized text) → skip re-embedding when the text did not change; detect stale vectors after an edit.
- `embedding_model` → retrieval only compares vectors from the *same* model, because vectors from different models are not comparable.
- **No HNSW index in v1.** Each user has tens of memories; an exact scan filtered by `user_id` is fast and has 100% recall. Approximate indexes combined with a `WHERE user_id = ?` filter can return fewer than top‑K rows. Add one only if per-user counts grow.
- `CREATE EXTENSION` needs elevated privileges. That is fine locally (the image's `POSTGRES_USER` is a superuser), but managed production databases may need a DBA to enable it.

## 6. Application ports

```java
interface UserPreferenceProfileRepositoryPort {
    Optional<UserPreferenceProfile> findByUserId(UserId userId);
    UserPreferenceProfile save(UserPreferenceProfile profile);   // upsert
    void deleteByUserId(UserId userId);
}

interface PreferenceMemoryRepositoryPort {
    PreferenceMemory save(PreferenceMemory memory);
    Optional<PreferenceMemory> findByIdAndUserId(PreferenceMemoryId id, UserId userId);
    List<PreferenceMemory> findByUserIdAndStatus(UserId userId, ConfirmationStatus status);
    List<PreferenceMemory> findIndexRetryCandidates(int maxAttempts, int limit);
    void deleteByIdAndUserId(PreferenceMemoryId id, UserId userId);
    void deleteAllByUserId(UserId userId);
}

interface PreferenceEmbeddingPort {
    EmbeddingVector embed(String text);            // throws PreferenceEmbeddingException
    String modelId();
}

interface PreferenceMemoryIndexPort {
    void upsert(PreferenceMemoryId id, UserId owner, EmbeddingVector vector, String contentHash);
    void delete(PreferenceMemoryId id, UserId owner);
    void deleteAll(UserId owner);
    List<RetrievedPreferenceMemory> searchSimilar(
            UserId owner, EmbeddingVector query, int topK, double minSimilarity);
}
```

Every read, delete, and search method takes `UserId`. No method finds a memory by ID alone, so cross-user access cannot happen by mistake.

## 7. Adapters

| Adapter | Implements | Notes |
|---------|------------|-------|
| JPA preference adapters | repository ports | Same pattern as `UserRepositoryAdapter`; JSONB list mapping |
| `SpringAiPreferenceEmbeddingAdapter` | `PreferenceEmbeddingPort` | Wraps `OpenAiEmbeddingModel`; checks that the returned length equals the configured dimensions; never logs text |
| `PgVectorPreferenceMemoryIndexAdapter` | `PreferenceMemoryIndexPort` | `JdbcTemplate`, parameterized SQL, `?::vector` |
| `DeterministicFakeEmbeddingAdapter` | `PreferenceEmbeddingPort` | **Test only.** Hashed bag-of-words → normalized 1536-d vector; similar wording gives similar vectors without any API |

Retrieval SQL (isolation lives in the `WHERE` clause):

```sql
SELECT m.id, m.content, m.origin, m.created_at,
       1 - (e.embedding <=> ?::vector) AS similarity
FROM preference_memory_embeddings e
JOIN preference_memories m ON m.id = e.memory_id
WHERE e.user_id = ?                       -- authenticated user
  AND m.user_id = ?                       -- defense in depth
  AND m.confirmation_status = 'CONFIRMED'
  AND e.embedding_model = ?
  AND 1 - (e.embedding <=> ?::vector) >= ?
ORDER BY e.embedding <=> ?::vector
LIMIT ?;
```

`<=>` is pgvector's cosine-distance operator; similarity = 1 − distance.

## 8. REST API contracts

All endpoints are under `/api/v1/users/me/preferences`. Identity always comes from `CurrentUserPort`. Accessing another user's memory returns **404**, not 403, so the response does not reveal that the memory exists.

### `GET /api/v1/users/me/preferences`

```json
{
  "profile": {
    "preferredGenres": ["alternative rock", "indie rock"],
    "preferredDecades": [1990, 2000],
    "preferredMoods": ["atmospheric"],
    "energy": "MEDIUM",
    "instrumental": null,
    "explicitContent": null,
    "updatedAt": "2026-11-30T15:00:00Z"
  },
  "memories": [
    {
      "id": "7b0c…",
      "content": "I enjoy atmospheric music and generally avoid slow ballads.",
      "origin": "ONBOARDING",
      "confirmationStatus": "CONFIRMED",
      "indexingStatus": "INDEXED",
      "createdAt": "2026-11-30T15:00:00Z"
    }
  ],
  "pendingSuggestionCount": 1
}
```

### `PUT /api/v1/users/me/preferences/profile` (onboarding and update)

```json
{
  "preferredGenres": ["alternative rock", "indie rock"],
  "preferredDecades": [1990, 2000],
  "preferredMoods": ["atmospheric"],
  "energy": "MEDIUM",
  "freeTextPreferences": ["I enjoy atmospheric music and generally avoid slow ballads."]
}
```

Returns `200` with the same shape as `GET`. `freeTextPreferences` are created as `CONFIRMED` (Q3). Structured fields are replaced wholesale (PUT semantics).

### `POST /api/v1/users/me/preferences/feedback`

```json
{
  "satisfied": false,
  "comment": "The playlist contained too many slow songs.",
  "rememberThis": "I prefer energetic music when exercising."
}
```

```json
{
  "feedbackRecorded": true,
  "suggestion": { "id": "c41e…", "confirmationStatus": "PENDING" }
}
```

`satisfied` contributes to aggregate metrics only. `comment` is validated (at most 1,000 characters) and then discarded: it is not stored, logged, embedded, or returned. `rememberThis` (optional, at most 500 characters) becomes a `PENDING` suggestion. Blank `rememberThis` returns `200` with `"suggestion": null`. The field name in the approved draft was `rememberForFuture`; the implemented contract is `rememberThis`.

### Suggestions and memory management

| Method | Path | Result |
|--------|------|--------|
| `GET` | `/suggestions` | Pending suggestions for the authenticated user, oldest first |
| `POST` | `/suggestions/{id}/confirm` | `200` memory, now `CONFIRMED`. Indexing is Phase 4 and is not attempted |
| `POST` | `/suggestions/{id}/reject` | `204`. A second reject is also `204` |
| `PUT` | `/memories/{id}` `{ "content": "…" }` | `200`; re-embedded, old vector replaced |
| `POST` | `/memories/{id}/reindex` | `200`; manual retry for `FAILED` |
| `DELETE` | `/memories/{id}` | `204`; row and vector removed |
| `DELETE` | `/` (whole preferences resource) | `204`; profile, memories, and vectors removed |

### Retrieval (Phase 5, standalone, for testing and inspection)

`POST /api/v1/users/me/preferences/memories/search` with `{ "query": "playlist for a rainy Sunday" }` returns the memories and similarity scores. It lets users see what would be retrieved and supports retrieval evaluation.

## 9. Sequence diagrams

### A. Onboarding

```mermaid
sequenceDiagram
  participant U as User
  participant C as UserPreferencesController
  participant S as ManagePreferenceProfileService
  participant CU as CurrentUserPort
  participant P as ProfileRepositoryPort
  participant M as MemoryRepositoryPort
  participant I as PreferenceIndexingService
  U->>C: PUT /preferences/profile
  C->>S: command (no userId in body)
  S->>CU: getCurrentUserId()
  S->>P: upsert structured profile (short TX)
  S->>M: save free text as CONFIRMED / NOT_INDEXED (same TX)
  S->>I: index(new memory ids) after commit
  S-->>C: profile + memories with indexing status
```

### B. Feedback confirmation

```mermaid
sequenceDiagram
  participant U as User
  participant F as PreferenceFeedbackService
  participant M as MemoryRepositoryPort
  participant I as PreferenceIndexingService
  U->>F: POST /feedback (rememberThis)
  F->>M: save PENDING suggestion
  Note over M: never embedded while PENDING
  U->>F: POST /suggestions/{id}/confirm
  F->>M: findByIdAndUserId (owner check)
  F->>M: confirm() → CONFIRMED
  Note over I: index(id) is Phase 4, after the confirmed row is committed
  U->>F: POST /suggestions/{id}/reject (alternative)
  F->>M: reject() → REJECTED (never indexed)
```

### C. Embedding and indexing

```mermaid
sequenceDiagram
  participant I as PreferenceIndexingService
  participant M as MemoryRepositoryPort
  participant E as PreferenceEmbeddingPort
  participant V as PreferenceMemoryIndexPort
  I->>M: load CONFIRMED memory (read, no open TX)
  I->>E: embed(content)  [external HTTP, no DB TX held]
  alt success
    I->>V: upsert ON CONFLICT(memory_id)
    I->>M: markIndexed (short TX)
  else failure
    I->>M: markIndexFailed(classification), attempts++
    Note over I: retried by scheduler or POST /reindex
  end
```

### D. User-scoped retrieval

```mermaid
sequenceDiagram
  participant R as PreferenceMemoryRetrievalService
  participant CU as CurrentUserPort
  participant E as PreferenceEmbeddingPort
  participant V as PreferenceMemoryIndexPort
  R->>CU: getCurrentUserId()
  R->>V: any indexed memories for user? (skip embed call if none)
  R->>E: embed(current request)
  R->>V: searchSimilar(userId, vector, topK, minSimilarity)
  Note over V: WHERE user_id = ? in SQL
  V-->>R: ≤ topK memories
```

### E. Personalized intent extraction (Phase 6, **blocked by §13**)

```mermaid
sequenceDiagram
  participant G as GeneratePlaylistService
  participant B as PersonalizedContextBuilder
  participant A as AiClientPort
  G->>B: build(userId, prompt)
  B-->>G: PersonalizedContext(structured, memories) or empty on failure
  G->>A: extractIntent(prompt, context)
  Note over A: Prompt sections: CURRENT REQUEST (priority),<br/>SAVED PREFERENCES (data, optional hints)
```

## 10. Indexing failure and retry

- Synchronous attempt right after confirm, edit, or onboarding, **outside** any DB transaction.
- On failure: memory stays `CONFIRMED`, `indexingStatus = FAILED`, attempts incremented, and an error *classification* is stored (`TIMEOUT`, `PROVIDER_ERROR`, `DIMENSION_MISMATCH`, `NOT_CONFIGURED`). No text is stored in the error.
- Retry: a `@Scheduled` sweeper (`app.preferences.indexing.retry-interval`) picks `FAILED`/`NOT_INDEXED` confirmed memories under `max-attempts`. There's also a manual `POST /memories/{id}/reindex`.
- Idempotent: the upsert is keyed by `memory_id`. A `content_hash` match skips the embed call.
- Embedding not configured (`OPENAI_EMBEDDING_API_KEY` empty): canonical data still saves and memories stay `NOT_INDEXED`. Retrieval returns empty.

## 11. Configuration

```yaml
app:
  preferences:
    embedding:
      enabled: true            # false → no embed calls; memories stay NOT_INDEXED
      model: text-embedding-3-small
      dimensions: 1536         # must equal vector(1536) in V5; checked at startup
    retrieval:
      top-k: 5
      min-similarity: 0.0      # disabled until calibrated (see below)
      max-context-chars: 1500
    indexing:
      retry-interval: PT5M
      max-attempts: 5
```

`min-similarity` starts at **0.0 (off)**. A threshold only makes sense after measuring score distributions with a synthetic retrieval dataset. It's model-specific, and arbitrary values silently drop relevant memories.

A startup check fails fast if `app.preferences.embedding.dimensions` differs from the column dimension.

## 12. Testing strategy

| Area | Approach |
|------|----------|
| Domain transitions | Plain unit tests |
| Services | Mockito ports, including owner checks and "PENDING never indexed" |
| Embedding adapter | Mocked `EmbeddingModel`; dimension mismatch; never logs text |
| pgvector adapter + isolation | Testcontainers `pgvector/pgvector:pg16` + Flyway: user A vs user B search/delete; top‑K; threshold; model filter |
| Controllers | MockMvc + test security; body cannot set the user |
| Retrieval quality | Synthetic memories + deterministic fake embeddings (later: reuse the eval framework) |

**Caveat:** Testcontainers tests are skipped when Docker is unavailable, which is the case on this machine today. The SQL-level isolation tests only *prove* isolation when Docker is running, either locally or in CI.

The test profile keeps excluding `OpenAiAutoConfiguration`, so no real embedding calls happen.

## 13. Compliance blocker (Q6)

Existing flows send Spotify track metadata (name, artist, album, year) to the LLM:

- `SearchSpotifyTracksTool` → `ToolTrackView` returned to the planner as tool results.
- `GeneratePlaylistService` → `CandidateTrackView` list in `candidate-selection-v1.txt`.

This feature does not extend those flows. Phase 6 stays blocked until **one** of the following:

1. **Written clarification from Spotify** that request-time use of Search results as LLM context (no training, no storage) is not "ingesting Spotify Content into an AI model" under Developer Policy §III.14, or
2. **Remediation:** the planner receives only counts and opaque IDs from tools, and candidate selection becomes deterministic Java ranking with no catalog text to the LLM.

Questions to send Spotify:

- Does passing Search API track/artist/album names to a third-party LLM *at request time*, solely to choose tracks for that user's playlist, count as "ingest into an AI model"?
- Does it matter whether the LLM provider retains or trains on prompts (zero-retention configuration)?
- Is any of this acceptable under Development Mode versus Extended Quota?

## 14. Phase 2 implementation notes ("Structured Preferences and Canonical Preference Storage")

Differences from the drafts above, decided during implementation:

- **Indexing columns moved to Phase 4.** V4 creates `preference_memories` without `indexing_status`, `indexing_attempts` or `last_indexing_error`. The embeddings migration will add them with `ALTER TABLE`, so no column exists before something writes it. The memory JSON has no `indexingStatus` field yet either.
- **Port method names** are explicit about semantics: `UserPreferenceProfileRepositoryPort.upsert` and `PreferenceMemoryRepositoryPort.insertAll`. Phase 3 adds update and lookup methods as needed.
- **Upsert** is one PostgreSQL statement, `INSERT … ON CONFLICT (user_id) DO UPDATE`. It keeps `created_at` and is safe under concurrent first saves.
- **Decades** accept multiples of 10 from 1900 up to the current decade.
- **Onboarding free text** that matches an existing confirmed memory is skipped (whitespace- and case-insensitive), so resubmitting the same form doesn't create duplicates. A user can have at most 50 confirmed memories.
- **Unreadable JSON** (for example an unknown enum value) now returns `400 MALFORMED_REQUEST` instead of `500`.
- **Feedback** (satisfied/comment/remember-this) is Phase 3. Phase 2 provides the domain factory `PreferenceMemory.suggestedFromFeedback`, which always creates `PENDING`. The schema has no column that could hold a general feedback comment.

## 15. Resolved decisions (Phase 1 review)

| Topic | Decision |
|-------|----------|
| Indexing retry | `@Scheduled` sweeper with max attempts **plus** manual `POST /memories/{id}/reindex` |
| Feedback `satisfied` / `comment` | Metrics only, not persisted; only `rememberThis` becomes a `PENDING` suggestion |
| Standalone retrieval endpoint | Exposed: `POST /api/v1/users/me/preferences/memories/search` |
| Local DB volume | Document "recreate the local volume" when switching to `pgvector/pgvector:pg16` |
| Compliance path | Phases 2–5 and 7 proceed; Phase 6 waits for written clarification from Spotify |

## 16. Phase 3 implementation notes ("Explicit Feedback and Preference Confirmation")

General feedback and a saved preference are different records. Satisfaction answers "how was this result?". `rememberThis` answers "what should the next request take into account?". Only the second one is stored, and only as `PENDING` until the user confirms it. Phase 4 may embed a confirmed memory and still leave the canonical row readable if embedding fails, because this phase never couples the two.

Lifecycle, enforced by `PreferenceMemory.confirm()` and `reject()`:

```text
PENDING → CONFIRMED
PENDING → REJECTED
```

Confirming an already confirmed suggestion returns it unchanged and does not increment the metric again. Rejecting an already rejected suggestion returns `204` the same way. `REJECTED → CONFIRMED` and `CONFIRMED → REJECTED` return `409`. A rejected preference can be suggested again only by a new `rememberThis` submission, which creates a new row.

Duplicate text uses the existing comparison key (trimmed, internal whitespace collapsed, case-insensitive):

- Already `PENDING` for this user: the existing suggestion is returned and no row is inserted.
- Already `CONFIRMED`: feedback is counted and `suggestion` is null.
- Previously `REJECTED`: a new `PENDING` row is created.

Confirmation uses the same cap as onboarding: 50 confirmed memories. The 51st confirmation returns `400` and the suggestion stays `PENDING`. Creating a pending suggestion does not count toward the cap.

Ownership is the `WHERE user_id = ?` on `findByIdAndUserId` and on `updateFromPending` (`AND confirmation_status = 'PENDING'`). A missing row and another user's row both surface as `404`. The request body has no user ID property.

`comment` is a field on the HTTP request only. `SubmitPreferenceFeedbackCommand` does not carry it, so the application service cannot persist or log it.

Transactions wrap the insert and the status update. Metrics run after the repository call succeeds. No Spotify or embedding client is invoked.

Counters, exported by Prometheus with a `_total` suffix and with no labels:

| Meter | Counts |
|-------|--------|
| `preference.feedback.submissions` | Accepted feedback submissions |
| `preference.feedback.satisfied` | Submissions with `satisfied: true` |
| `preference.feedback.unsatisfied` | Submissions with `satisfied: false` |
| `preference.suggestions.created` | New pending rows |
| `preference.suggestions.confirmed` | Real `PENDING → CONFIRMED` transitions |
| `preference.suggestions.rejected` | Real `PENDING → REJECTED` transitions |

Repeated confirm, repeated reject, a reused pending duplicate, and a comment-only submission do not increment the suggestion counters.

### Feedback creates a pending suggestion

```mermaid
sequenceDiagram
  participant U as User
  participant C as UserPreferencesController
  participant F as PreferenceFeedbackService
  participant CU as CurrentUserPort
  participant M as PreferenceMemoryRepositoryPort
  U->>C: POST /feedback (satisfied, comment, rememberThis)
  Note over C: comment validated then dropped
  C->>F: command without comment or userId
  F->>CU: getCurrentUserId()
  F->>M: insert PENDING when rememberThis is new
  F-->>C: feedbackRecorded, suggestion id
```

### Confirmation

```mermaid
sequenceDiagram
  participant U as User
  participant C as UserPreferencesController
  participant F as PreferenceFeedbackService
  participant M as PreferenceMemoryRepositoryPort
  U->>C: POST /suggestions/{id}/confirm
  C->>F: confirm(id)
  F->>M: findByIdAndUserId
  F->>F: PreferenceMemory.confirm()
  F->>M: updateFromPending (user_id and PENDING)
  Note over M: CONFIRMED row is durable without an embedding
  F-->>C: 200 confirmed memory
```

CSRF applies to every POST above. `GET /suggestions` does not require a token. There is no exclusion for these paths.
