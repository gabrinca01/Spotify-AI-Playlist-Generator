# Preference memory quick start

`PreferenceMemoryWalkthroughTest` sends seven HTTP requests through the real controllers and checks the rows in PostgreSQL. You do not log in with Spotify, open a browser, or run SQL yourself.

The test user is a test principal. CSRF stays on. Spotify, Groq, and OpenAI are not called.

## Run it

1. Start Docker Desktop. The test starts its own PostgreSQL container. It does not use your local database volume.
2. In IntelliJ, open `PreferenceMemoryWalkthroughTest`.
3. Click the green arrow next to `shouldDemonstrateCompletePreferenceLifecycle` and choose **Debug**.

From a terminal:

```powershell
mvn -Dtest=PreferenceMemoryWalkthroughTest test
```

The test fails if Docker is not running. It is not skipped.

## Where to break

Put a breakpoint on the first line of each comment:

1. `STEP 1: SAVE INITIAL PREFERENCES`
2. `STEP 2: SUBMIT FEEDBACK`
3. `STEP 3: RETRIEVE SUGGESTIONS`
4. `STEP 4: CONFIRM SUGGESTION`
5. `STEP 5: REJECT SUGGESTION`
6. `STEP 6: CHECK DUPLICATES`
7. `STEP 7: VERIFY DATABASE STATE`

Press the bug icon. F8 runs to the next line, F9 runs to the next breakpoint. Inspect `onboardingResponse`, `pendingSuggestion`, `confirmedSuggestion`, `rejectedSuggestion`, and `finalDatabaseState`.

## What the steps show

| Step | What you should see |
|---|---|
| 1 | Genres, decades, and energy are saved. The sentence is a confirmed memory with indexing status `PENDING`. |
| 2 | `rememberThis` becomes a suggestion: confirmation `PENDING`, indexing `NOT_APPLICABLE`. The general comment is not stored. |
| 3 | The suggestions endpoint returns that one pending suggestion. |
| 4 | Confirm changes it to `CONFIRMED`, sets indexing to `PENDING`, and fills `confirmedAt`. |
| 5 | A second suggestion becomes `REJECTED` and `NOT_APPLICABLE`. The pending list is empty. |
| 6 | Sending the same live sentence again does not insert another live row. |
| 7 | The profile, the two confirmed memories, and the rejected memory match the steps above. The embedding table for this user has no rows. |

## Indexing and search

Saving and confirming a memory does not create an embedding during the request. This walkthrough keeps indexing turned off, so confirmed memories stay `PENDING` and the embedding table stays empty.

When `PREFERENCE_INDEXING_ENABLED=true` and `PREFERENCE_INDEXING_WORKER_ENABLED=true`, a background worker picks up `PENDING` memories, embeds them, stores the vectors, and marks them `INDEXED`. When `PREFERENCE_RETRIEVAL_ENABLED=true`, `POST /api/v1/users/me/preferences/memories/search` finds the signed-in user's closest indexed memories.

See [DEBUGGING-GUIDE.md](DEBUGGING-GUIDE.md) for the indexing and search breakpoints and [RETRIEVAL.md](RETRIEVAL.md) for how search works.
