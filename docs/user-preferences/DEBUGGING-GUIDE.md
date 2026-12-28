# Debugging user preference memory

This guide uses the application you already have. You log in with Spotify. Breakpoints are ordinary IDE breakpoints. Nothing in this guide changes security, CSRF, or the embedding provider.

The flows you can follow from a browser request are onboarding, feedback, confirm, and reject. Those requests write canonical text and a status. They do not call OpenAI, Groq, or Spotify's catalog.

Embedding generation, vector upsert, and background indexing run separately in a background worker. Semantic retrieval has its own search endpoint. Both are off by default, and scenarios 5–8 show how to turn them on and follow them.

## Start the debugger in IntelliJ

1. Start only the database. The `app` service is behind the `full` profile and is not required.

   ```powershell
   docker compose up postgres -d
   ```

   The image is `pgvector/pgvector:0.8.7-pg16-bookworm`. If this container was previously created from `postgres:16-alpine`, Docker will refuse the old volume. Recreating `spotify-ai-playlist-generator_postgres_data` deletes every local row. Do that only when you mean to. The command is in `docs/DEPLOYMENT.md`.

2. Copy `.env.example` to `.env` if you have not already. Spotify login needs `SPOTIFY_CLIENT_ID`, `SPOTIFY_CLIENT_SECRET`, and `TOKEN_ENCRYPTION_KEY`. Leave `PREFERENCE_INDEXING_ENABLED=false`. `spring-dotenv` reads `.env` from the working directory. Do not paste secrets into the run configuration.

3. Open the project in IntelliJ from `pom.xml` and wait until Maven import finishes. The project SDK is Java 21.

4. Create a Spring Boot run configuration:

   - Run, Edit Configurations, then **+**, then **Spring Boot** (or **Application** if Spring Boot is not listed).
   - Name: `Debug local (Spotify login)`.
   - Main class: `com.gabriele.spotifyai.SpotifyAiPlaylistGeneratorApplication`.
   - Active profiles: `local`.
   - Working directory: the folder that contains `pom.xml` and `.env`.
   - JRE: 21.

5. Press the bug icon, not the play icon. Play starts the app and ignores breakpoints. The bug icon is Debug.

6. Open `http://127.0.0.1:8080` and log in with Spotify. The session cookie is `JSESSIONID`. The CSRF cookie is `XSRF-TOKEN`.

7. Click the gutter next to a line listed below. A red circle is the breakpoint. Trigger the request in the browser. IntelliJ stops in this JVM. The browser waits until you resume.

8. In the Debug tool window, Variables is the current frame and the call stack is the frames above it. F8 steps over, F7 steps into, Shift+F8 steps out, and F9 resumes. Alt+F8 evaluates an expression. After the request finishes, run a query from `docs/user-preferences/debug-queries.sql`:

   ```powershell
   docker exec -it spotify-ai-postgres psql -U spotify_ai -d spotify_ai
   ```

   Then paste the query. `\q` leaves psql.

The same process from a terminal, without the debugger:

```powershell
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

Cursor can start the same main class from **Debug local (Spotify login)** in `.vscode/launch.json`. Its step keys differ: F10 steps over, F11 steps into, and F5 resumes.

### Run one existing test in IntelliJ

The browser walkthrough above is the way to see a real Spotify session and real PostgreSQL together. The JUnit tests are separate processes. Debug one by opening the class and clicking the gutter icon next to the method, then choosing Debug.

| Test | What it exercises | What it does not do |
|---|---|---|
| `UserPreferencesControllerIntegrationTest` | Controller, security, CSRF, and services. Profile is `test` plus `oauth`. | No PostgreSQL. Repositories are in memory. Login is a test principal, not Spotify. |
| `PreferenceFeedbackIntegrationTest` | Feedback, confirm, and reject over HTTP. | Same as the controller test. |
| `PreferencePersistenceIntegrationTest` | Flyway V1–V9 and the JPA adapters on the pgvector Testcontainers image. | No HTTP and no Spotify. Docker must be running. |
| `OpenAiPreferenceEmbeddingAdapterTest` | The embedding adapter with a mocked model. | No OpenAI call, and no request from the running app. |
| `OllamaPreferenceEmbeddingAdapterTest` | The Ollama adapter against a stubbed HTTP server. | No real Ollama model. |
| `PreferenceMemoryIndexIntegrationTest` | Vector upserts in PostgreSQL. | No embedding provider. Docker must be running. |
| `PreferenceMemoryIndexingIntegrationTest` | Claims, indexing outcomes, retries, and stale-claim recovery in PostgreSQL. | No scheduled worker and no real embedding provider. Docker must be running. |
| `PreferenceMemorySearchIntegrationTest` | User-scoped cosine search in PostgreSQL. | No HTTP and no real embedding provider. Docker must be running. |

A test debug session does not attach to the application you started with the Spring Boot configuration. Stop on the test's own breakpoint. The line numbers in the scenarios below are the production classes those tests call.

### Send a preference request from the browser

Stay on `http://127.0.0.1:8080` after login. Open the developer console. The header `X-XSRF-TOKEN` accepts the raw cookie value.

```javascript
const token = decodeURIComponent(
  document.cookie.split("; ").find((c) => c.startsWith("XSRF-TOKEN=")).split("=")[1]
);

async function preferences(method, path, body) {
  const response = await fetch(path, {
    method,
    credentials: "same-origin",
    headers: {
      "Content-Type": "application/json",
      "X-XSRF-TOKEN": token
    },
    body: body === undefined ? undefined : JSON.stringify(body)
  });
  const text = await response.text();
  console.log(response.status, text);
  return text ? JSON.parse(text) : null;
}
```

Bean validation runs before the controller method. A breakpoint on the controller line is reached only after validation succeeds. To watch a rejected body, break in `GlobalExceptionHandler.handleBeanValidation` (line 54) or `handleValidation` (line 48).

## Scenario 1 — onboarding

```javascript
await preferences("PUT", "/api/v1/users/me/preferences/profile", {
  preferredGenres: ["alternative rock", "indie rock"],
  preferredDecades: [1990, 2000],
  preferredMoods: ["atmospheric"],
  energy: "MEDIUM",
  instrumental: "PREFERRED",
  freeTextPreferences: [
    "I enjoy atmospheric music and generally avoid slow ballads."
  ]
});
```

| Stop | Class and line | What this layer owns | Inspect | After you continue |
|---|---|---|---|---|
| 1 | `UserPreferencesController.saveProfile`, line 70 | HTTP boundary. The method parameter is already a `SavePreferenceProfileRequest`. | `request.preferredGenres()`, `request.energy()`, `request.freeTextPreferences()`. There is no user id field. | The mapper builds a command. |
| 2 | `PreferenceWebMapper.toCommand`, line 69 | DTO to application command. Still no database and no security lookup. | The returned `SavePreferenceProfileCommand`. Genres are still the raw request strings. | `ManagePreferencesUseCase.saveProfile`. |
| 3 | `ManagePreferenceProfileService.saveProfile`, line 63 | Application entry. This method is not `@Transactional`. It delegates to the Spring proxy so the transaction starts on the next call. | `command`. `self` is the proxied service. | Step into `saveProfileInTransaction`. The transaction opens here. |
| 4 | `SecurityContextCurrentUserAdapter.getCurrentUserId`, line 22 | Owner. Called from line 72 of the service. | `authentication.getPrincipal()`. It must be an `ApplicationUserPrincipal`. `userId` is the UUID from the `users` row created at Spotify login, not the Spotify id string. | Back in the service, `userId` is that value. |
| 5 | `ManagePreferenceProfileService.toStructuredPreferences`, line 109 | Domain validation of the structured fields. | Step into the `StructuredPreferences` compact constructor, line 38. Genres become trimmed, lowercased, and deduplicated. An illegal value throws `IllegalArgumentException`, which line 117 wraps as `ValidationException`. | A `StructuredPreferences` record. |
| 6 | `PreferenceMemory.confirmedFromOnboarding`, line 72 | Domain factory. Called from `newOnboardingMemories`, line 136. | `content` after `normalizeContent` (line 249): trimmed, single spaces. `confirmationStatus` is `CONFIRMED`. `indexingStatus` is `PENDING`. `confirmedAt` is non-null. The domain class has no JPA annotations. | One `PreferenceMemory` in `created`, unless the comparison key was already stored. |
| 7 | `PreferenceMemoryRepositoryAdapter.insertAll`, line 32 | Port implementation. The application called `PreferenceMemoryRepositoryPort`, and Spring injected this adapter because the profile is not `test`. | `memories` is the domain list. `mapper.toNewEntity` is line 42 of `PreferencePersistenceMapper`. | `PreferenceMemoryEntity` with string statuses and `newEntity=true`. |
| 8 | `UserPreferenceProfileRepositoryAdapter.upsert`, line 39 | Profile write. `user_id` is the primary key, so a second save updates the same row. | `userId`, `preferences.preferredGenres()` already normalized. | Hibernate runs the upsert. The transaction is still open. |
| 9 | `PreferenceMemoryRepositoryAdapter.insertAll`, line 36 | Flush. The unique index on live text is checked here, not at the later commit. | After the line, `stored` is the persisted domain objects. | `saveProfileInTransaction` returns. The transaction interceptor commits when that method returns to the proxy. |
| 10 | `PreferenceWebMapper.toResponse`, line 80 | Response DTO. Confirmed memories only. Pending suggestions are a count. | `result.confirmedMemories()`, `result.pendingSuggestionCount()` is `0`. | HTTP 200. |

Then run the profile query and the "shows content" memory query. Expect one profile row and one memory with `confirmation_status = CONFIRMED` and `indexing_status = PENDING`. `preference_memory_embeddings` stays empty.

A second PUT with the same sentence does not insert another memory. `newOnboardingMemories` line 140 skips a comparison key already in `seen`. The profile row is replaced.

## Scenario 2 — feedback

```javascript
await preferences("POST", "/api/v1/users/me/preferences/feedback", {
  satisfied: false,
  comment: "The experience was not quite what I wanted.",
  rememberThis: "I prefer energetic music when exercising."
});
```

| Stop | Class and line | What this layer owns | Inspect | After you continue |
|---|---|---|---|---|
| 1 | `UserPreferencesController.submitFeedback`, line 93 | HTTP boundary. `comment` is still on the request record. | `request.satisfied()`, `request.comment()`, `request.rememberThis()`. | The mapper drops the comment. |
| 2 | `PreferenceWebMapper.toFeedbackCommand`, line 32 | The command is the security boundary for this text. | The constructor arguments are `request.satisfied()` and `request.rememberThis()`. `SubmitPreferenceFeedbackCommand` has no comment field. | `PreferenceFeedbackService.submit`. |
| 3 | `PreferenceFeedbackService.submitInTransaction`, line 75 | Transaction starts on this method. Owner lookup is the same adapter as scenario 1. | `command.rememberThis()`. `command.satisfied()` is `false`. | `remember`. |
| 4 | `PreferenceMemory.suggestedFromFeedback`, line 86 | Factory for an unconfirmed suggestion. | `confirmationStatus` is `PENDING`. `indexingStatus` is `NOT_APPLICABLE`. `confirmedAt` is `null`. `origin` is `EXPLICIT_FEEDBACK`. | Duplicate check on lines 150 and 154. A new sentence is inserted at line 157. |
| 5 | `PreferenceFeedbackService.submitInTransaction`, line 77 | Metrics after a successful repository call. | `remembered.created()` is `true` the first time. `metrics` is `ApplicationMetrics`. | Counters move. The response contains the suggestion id and `PENDING`. The comment is not in the JSON. |

The memory query shows a second row: `PENDING`, `NOT_APPLICABLE`, origin `EXPLICIT_FEEDBACK`. The comment is in no table. Satisfaction is only a Micrometer counter (`preference.feedback.submissions` and `preference.feedback.unsatisfied`), visible at `http://127.0.0.1:8080/actuator/prometheus` if that endpoint is enabled for your user. It is not a row.

Sending the same `rememberThis` again hits line 151 and returns the existing suggestion. `created` is false, so `recordSuggestionCreated` does not run.

## Scenario 3 — confirm

Use the `id` from the feedback response.

```javascript
await preferences("POST", "/api/v1/users/me/preferences/suggestions/PASTE-ID/confirm");
```

| Stop | Class and line | What this layer owns | Inspect | After you continue |
|---|---|---|---|---|
| 1 | `UserPreferencesController.confirmSuggestion`, line 118 | Path id is a string. | `id`. | `parseId` (line 165) builds a `PreferenceMemoryId` or throws `ValidationException` for a non-UUID. |
| 2 | `PreferenceFeedbackService.confirm`, line 96 | Use case. The transaction is this method. | `id`. | `getCurrentUserId`, then `requireOwned` line 171. |
| 3 | `PreferenceMemoryRepositoryAdapter.findByIdAndUserId`, line 60 | User-scoped read. The query is `findByIdAndUserId` on `PreferenceMemoryJpaRepository` line 27. | The entity's `userId` matches the principal. Another user's id yields an empty `Optional`, then `ResourceNotFoundException` at line 173. The HTTP status is 404 from `GlobalExceptionHandler.handleNotFound` line 84. | A `PreferenceMemory` with `PENDING`. |
| 4 | `PreferenceMemory.confirm`, line 120 | Domain transition. The method returns a new instance. The pending instance is unchanged. | On the returned object: `confirmationStatus` is `CONFIRMED`, `indexingStatus` is `PENDING`, `confirmedAt` and `updatedAt` are now, `createdAt` is the original instant. | Cap check at line 102. The 51st confirmed memory throws `ValidationException` and the transaction rolls back, so the row stays `PENDING`. |
| 5 | `PreferenceMemoryRepositoryAdapter.updateFromPending`, line 113 | Conditional update. The JPQL is `PreferenceMemoryJpaRepository` lines 35–44: the row must still be `PENDING` and owned by this user. | `memory.getIndexingStatus()` is `PENDING`. The method returns `true` when `updated == 1`. | Metric `recordSuggestionConfirmed` at line 111. Response 200. |

The database row is now `CONFIRMED` and `PENDING`. `PENDING` here means the memory is eligible for the indexing worker. With indexing off, `preference_memory_embeddings` stays empty. Scenario 7 shows the worker picking it up. Confirming the same id again returns at line 99 without another update and without another metric increment.

## Scenario 4 — reject

Submit a different `rememberThis`, then:

```javascript
await preferences("POST", "/api/v1/users/me/preferences/suggestions/PASTE-ID/reject");
```

| Stop | Class and line | What this layer owns | Inspect | After you continue |
|---|---|---|---|---|
| 1 | `UserPreferencesController.rejectSuggestion`, line 131 | HTTP boundary. Response is 204 with no body. | `id`. | `PreferenceFeedbackService.reject`. |
| 2 | `PreferenceMemory.reject`, line 138 | Domain transition. | Returned object: `REJECTED`, `indexingStatus` is `NOT_APPLICABLE`, `confirmedAt` is `null`. The constructor at line 59 rejects a non-confirmed memory that is eligible for indexing, so a rejected memory cannot be marked `PENDING`. | `updateFromPending` writes both columns. |
| 3 | `PreferenceFeedbackService.reject`, line 129 | Metric only after the update returns true. | `updated` path already finished. | HTTP 204. |

The rejected query shows `indexing_status = NOT_APPLICABLE`. The embeddings query does not gain a row. Rejecting again returns at line 122. Confirming a rejected id calls `confirm()`, which throws `IllegalStateException` at line 125. `transition` (line 192) turns that into `ConflictException`. `handleConflict` line 90 returns 409. The row stays rejected.

The same text can be submitted again later. Rejected rows are outside `uq_pref_mem_live_text`, so `remember` inserts a new `PENDING` row.

## Scenario 5 — embedding generation

`PreferenceEmbeddingPort` has two callers: `IndexPreferenceMemoryService` during background indexing and `SearchPreferenceMemoriesService` during search. Onboarding, feedback, confirm, and reject do not call it.

The embedding client is created when `PREFERENCE_INDEXING_ENABLED=true` or `PREFERENCE_RETRIEVAL_ENABLED=true`. Otherwise `DisabledPreferenceEmbeddingAdapter` is used. `PREFERENCE_EMBEDDING_PROVIDER` selects the provider:

- `openai` (default) uses `OpenAiPreferenceEmbeddingAdapter` with `text-embedding-3-small` and 1536 dimensions. It needs an `OPENAI_EMBEDDING_API_KEY` that differs from the Groq chat key.
- `ollama` uses `OllamaPreferenceEmbeddingAdapter`. For the local model, set `PREFERENCE_EMBEDDING_MODEL=bge-m3` and `PREFERENCE_EMBEDDING_DIMENSIONS=1024`, and run Ollama at `PREFERENCE_EMBEDDING_BASE_URL` (default `http://localhost:11434`).

`PreferenceIndexingConfigurationGuard` stops startup when these settings are inconsistent.

To see the adapter without a paid call, debug the unit test `OpenAiPreferenceEmbeddingAdapterTest.shouldRequestTheApprovedModelAndAccept1536Values`. The `EmbeddingModel` is a mock.

| Stop | Line | Inspect |
|---|---|---|
| `OpenAiPreferenceEmbeddingAdapter.embed` | 52 | `text` is the test sentence. `model` is `text-embedding-3-small`. `dimensions` is `1536`. |
| `embeddingModel.call` | 60 | After this line, `response.getResults().get(0).getOutput().length` is `1536`. The first values are whatever the mock returned (`0.5` at index 0 in that test). |
| `EmbeddingVector.of` | 38 | Rejects an invalid model id, an empty array (line 47), the wrong length (line 51), and NaN or infinity. The stored array is a copy. `toString()` prints model and length, not the numbers. |
| `OllamaPreferenceEmbeddingAdapter.embed` | 78 | Debug `OllamaPreferenceEmbeddingAdapterTest.shouldExtract1024ValuesFromTheEmbedEndpoint`. `BoundedTransientRetry` retries transient failures, and the `preference-embedding` circuit breaker wraps the call. |

`FakePreferenceEmbeddingAdapter` is loaded only in the `test` profile. Its numbers are a hash spread across 1536 positions. They are repeatable. They are not distances in meaning.

## Scenario 6 — vector persistence

`PgVectorPreferenceMemoryIndexAdapter.upsert` writes `preference_memory_embeddings`. It is called from `IndexPreferenceMemoryService.index` at line 62. No browser request writes a vector directly.

| Stop | Class and line | Inspect |
|---|---|---|
| 1 | `IndexPreferenceMemoryService.index`, line 62 | `vector` is the validated `EmbeddingVector`. `contentHash` is the SHA-256 of the memory text. |
| 2 | `PgVectorPreferenceMemoryIndexAdapter.upsert`, line 61 | The owner, model, dimensions, vector literal, and hash are bound as SQL parameters. |
| 3 | `IndexPreferenceMemoryService.index`, line 63 | `markIndexed` moves the memory from `PROCESSING` to `INDEXED`. |

`memory_id` is the primary key, so a second upsert replaces the existing vector. V8 ties each embedding to the owner of its memory, and V9 lets the column hold vectors of different lengths as long as each matches its declared `dimensions`. Deleting a memory cascades to its vector.

Debug `PreferenceMemoryIndexIntegrationTest.shouldReplaceTheVectorOnASecondUpsert` to watch this without a provider. The embeddings query in `debug-queries.sql` shows the stored model, dimensions, and hash.

## Scenario 7 — background indexing

Set `PREFERENCE_INDEXING_ENABLED=true` and `PREFERENCE_INDEXING_WORKER_ENABLED=true`, configure a provider from scenario 5, and restart the application. `PreferenceIndexingWorkerConfiguration` then runs `PreferenceMemoryIndexingWorker.poll` with a 30-second delay between runs. Confirm does not wait for the worker.

| Stop | Class and line | Inspect |
|---|---|---|
| 1 | `PreferenceMemoryIndexingWorker.poll`, line 70 | Each poll recovers abandoned claims, requeues due failures, and then loads pending ids. |
| 2 | `PreferenceMemoryIndexingWorker.recoverAbandoned`, line 86 | Claims stuck in `PROCESSING` longer than the 2-minute lease become `FAILED` with `PROCESSING_TIMEOUT`. |
| 3 | `PreferenceMemoryIndexingWorker.requeueDue`, line 99 | Due `FAILED` memories under the attempt limit go back to `PENDING`. |
| 4 | `PreferenceMemoryIndexingWorker.poll`, line 73 | `pending` holds up to 10 confirmed `PENDING` memories, oldest first. |
| 5 | `PreferenceMemoryRepositoryAdapter.claimForIndexing`, line 73 | One atomic update moves the row to `PROCESSING` and increments `indexing_attempts`. A concurrent claim gets nothing. |
| 6 | `IndexPreferenceMemoryService.index`, line 59 | The embedding call runs outside any database transaction. |
| 7 | `IndexPreferenceMemoryService.recordFailure`, line 95 | On failure, `IndexingRetryPolicy` sets `next_retry_at`. The delay starts at 30 seconds and doubles up to 10 minutes. After 3 attempts, `next_retry_at` is null. |

One failed memory does not stop the rest of the batch. Avoid holding a breakpoint inside an active claim for more than 2 minutes, because the lease can expire.

To queue an `INDEXED` or `FAILED` memory again:

```javascript
await preferences("POST", "/api/v1/users/me/preferences/memories/PASTE-ID/reindex");
```

`UserPreferencesController.reindex` (line 146) calls `ReindexPreferenceMemoryService.request` (line 36). The memory returns to `PENDING` with its attempts reset, and the response is 202. The worker creates the new vector on a later poll.

## Scenario 8 — semantic retrieval

Set `PREFERENCE_RETRIEVAL_ENABLED=true` and restart. Search only returns memories that are `INDEXED`, so index at least one memory first.

```javascript
await preferences("POST", "/api/v1/users/me/preferences/memories/search", {
  query: "music for a workout",
  limit: 5
});
```

| Stop | Class and line | Inspect |
|---|---|---|
| 1 | `UserPreferencesController.search`, line 161 | `request.query()` and `request.limit()`. The user comes from the session. |
| 2 | `SearchPreferenceMemoriesService.retrieve`, line 104 | Returns unavailable immediately when retrieval is off. |
| 3 | `SearchPreferenceMemoriesService.retrieve`, line 125 | The query is embedded on a separate virtual thread named `preference-retrieval-embedding`. Break inside the embedding adapter to follow it. |
| 4 | `PgVectorPreferenceMemorySearchAdapter.search`, line 66 | Exact cosine search over this user's confirmed, indexed memories with the same model and dimensions. |
| 5 | `SearchPreferenceMemoriesService.retrieve`, line 178 | `CosineDistanceFilter` applies the optional cutoff. |
| 6 | `SearchPreferenceMemoriesService.search`, line 193 | `result.status()` is `FOUND`, `NO_RELEVANT_PREFERENCES`, or `RETRIEVAL_UNAVAILABLE`. |

The whole search has a 20-second deadline by default, so a long pause at a breakpoint can end in a timeout. [RETRIEVAL.md](RETRIEVAL.md) describes the filters and the optional reranking strategy.

## Scenario 9 — failures you can trigger

| What you send | Where it stops | Transaction | Canonical text | HTTP |
|---|---|---|---|---|
| Genre list longer than 10, or energy `"LOUD"` | Bean validation before `saveProfile`, or `StructuredPreferences` line 38 if it gets that far. `handleBeanValidation` line 54, or `handleValidation` line 48. | No transaction for bean validation. A domain `ValidationException` inside `saveProfileInTransaction` rolls the transaction back. | Unchanged. | 400 |
| `rememberThis` of 501 characters | Bean validation on `SubmitPreferenceFeedbackRequest`. | None. | Unchanged. | 400 |
| Blank `rememberThis` | `remember` line 140 returns `Remembered.none()`. | The feedback transaction commits. No memory insert. | Unchanged. Satisfaction metric still increments. | 200, `suggestion` null |
| Confirm another user's id, or a random UUID | `requireOwned` line 173. | The confirm transaction rolls back. | Their rows are untouched. You learn nothing about whether the id exists. | 404 |
| Confirm a rejected id | `PreferenceMemory.confirm` line 125, then `ConflictException`. | Rolls back. | Stays `REJECTED` / `NOT_APPLICABLE`. | 409 |
| Reject a confirmed id | `PreferenceMemory.reject` line 142. | Rolls back. | Stays `CONFIRMED`. | 409 |
| 51st confirmed memory | `confirm` line 103, or onboarding line 78. | Rolls back. | The pending suggestion stays pending. Existing confirmed rows stay. | 400 |
| Same live text twice, concurrently | Unique index `uq_pref_mem_live_text`. `insertAll` flush throws `DataIntegrityViolationException`. `submit` line 63 runs the transaction again. | The first transaction is aborted by PostgreSQL. The retry sees the winning row. | One row. | 200 |
| `PUT` or `POST` without `X-XSRF-TOKEN` | `CsrfFilter`, before the controller. | None. | Unchanged. | 403 |
| Reindex while the worker is off | `ReindexPreferenceMemoryService.request` line 39, then `handleIndexingUnavailable` line 96. | None. | Unchanged. | 503 |
| Reindex an unconfirmed or `PROCESSING` memory | `ReindexPreferenceMemoryService.request`. | None. | Unchanged. | 409 |
| Search while retrieval is off | `SearchPreferenceMemoriesService.retrieve` line 104, then `handleRetrievalUnavailable` line 102. | None. | Unchanged. | 503 |
| No `JSESSIONID` | `SecurityContextCurrentUserAdapter` is not reached. The entry point returns 401. | None. | Unchanged. | 401 |

Database-down and provider-down are not part of this login walkthrough. Stopping the Postgres container makes the next request fail in Hikari before a preference method commits. An embedding provider failure during indexing marks the memory `FAILED` with a short error code from `OpenAiPreferenceEmbeddingAdapter.translate` or the Ollama adapter. The same failure during search returns 503.

## What a breakpoint is teaching you

| You are in | Responsibility |
|---|---|
| `UserPreferencesController` | HTTP, status codes, and DTO types. No SQL and no owner lookup. |
| `PreferenceWebMapper` | Drops the feedback comment. Does not normalize genres. |
| `ManagePreferenceProfileService` and `PreferenceFeedbackService` | Order of work, transactions, cap, and metrics. They depend on ports. |
| `SecurityContextCurrentUserAdapter` | The only place a preference write learns who the user is. |
| `PreferenceMemory` and `StructuredPreferences` | Rules that stay true with any database. |
| `PreferencePersistenceMapper` and the adapters | Domain objects become rows. The `test` profile uses the in-memory adapters instead, which is why the MockMvc tests do not need Docker. |
| `PreferenceMemoryJpaRepository.updateFromPending` | The database also refuses to confirm a row that is no longer pending. |
| `PreferenceMemoryIndexingWorker` and `IndexPreferenceMemoryService` | Background scheduling, claims, and retries. The provider call stays outside transactions. |
| `SearchPreferenceMemoriesService` | Read-only search with a deadline and a typed outcome. |
