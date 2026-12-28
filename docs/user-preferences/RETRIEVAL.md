# Preference memory retrieval

Semantic retrieval answers one question: which confirmed preference sentences written by the signed-in user are closest to a sentence that same user just typed?

It is read-only. It does not create memories, edit them, or call playlist generation.

## Query embedding

`POST /api/v1/users/me/preferences/memories/search` takes `{ "query", "limit" }`. The user id comes from the session. `SearchPreferenceMemoriesService.retrieve()` embeds `query` through `PreferenceEmbeddingPort` and passes that vector to `PreferenceMemorySearchPort`. The vector is a parameter of one `SELECT`. It is not inserted into `preference_memory_embeddings`, and the query text is not logged or stored as a preference.

Application services should call `retrieve()` and branch on `FOUND`, `NO_RELEVANT_PREFERENCES`, or `RETRIEVAL_UNAVAILABLE`. The HTTP `search()` method maps the first two to a list and maps unavailable to `503 RETRIEVAL_UNAVAILABLE`. An empty list is a successful search with no accepted memories, not an infrastructure failure.

The only text sent to the embedding provider for this feature is that explicit query, or, during indexing, a confirmed preference sentence. Spotify catalogue data, listening history, and playlist metadata are not sent.

Retrieval is off unless `PREFERENCE_RETRIEVAL_ENABLED=true`. While it is off the endpoint returns 503 `RETRIEVAL_UNAVAILABLE` and does not call the embedding provider. Turning retrieval on enables the embedding client. It does not enable `PREFERENCE_INDEXING_WORKER_ENABLED`. Indexing and retrieval stay independent.

## Exact search

The PostgreSQL adapter runs an exact cosine-distance search (`<=>`) with these predicates in the SQL itself:

- `preference_memory_embeddings.user_id` equals the authenticated user
- the memory join matches both `memory_id` and `user_id`, and `preference_memories.user_id` is the same user
- `confirmation_status = 'CONFIRMED'`
- `indexing_status = 'INDEXED'`
- `embedding_model` equals the query vector's model
- `dimensions` equals the query vector's length

Distance is ascending. The public limit is 1 to 10, default 5. There is no fallback to another user's rows or to memories that are not indexed.

`app.preferences.retrieval.max-cosine-distance` is optional. Leave it blank to keep every neighbour the query returns. Set it to a number from 0 to 2 to drop matches whose cosine distance is greater than that cutoff. A distance equal to the cutoff is kept. The cutoff is applied after the user-scoped SQL, so it does not relax the user, model, dimension, confirmed, or indexed predicates. It is not a probability or a confidence score. It is specific to the embedding model: a cutoff chosen for `bge-m3` must be recalibrated before use with another model. Do not set it from the calibration split alone. Review the held-out validation report first. No production default is configured.

A reindex leaves the previous vector in place until the new one is written, but the memory's status is `PENDING` during that time. The `INDEXED` predicate hides that stale vector. Vectors from a different model are excluded rather than compared.

The default strategy is `embedding-only-v1`. Production search does not call a cross-encoder unless an operator explicitly selects `embedding-reranker-abstention-v1`, enables `app.preferences.rerank.enabled`, and sets abstention thresholds. Milestone 5 synthetic thresholds are never defaults. See [PRODUCTION-READINESS.md](PRODUCTION-READINESS.md).

## Why there is no HNSW index

V7 already created the B-tree `idx_pref_emb_user_model` on `(user_id, embedding_model)`. That is the filter for this query. A second B-tree on `user_id` alone would repeat the leading column, so no V9 migration was added. With sequential scans disabled, `EXPLAIN ANALYZE` of the search uses `idx_pref_emb_user_model`.

Exact search is the initial plan because each user has a small, deliberately limited set of memories, exact nearest neighbour has perfect recall, and an approximate index combined with a `user_id` filter can return fewer than the requested rows. HNSW would become worth a later migration only if per-user indexed counts grow into the hundreds, the exact sort shows up as a measured latency problem, and a recall check shows that a filtered approximate scan returns the same top results as this exact query.

## Retrieved memories are data

A match is a memory id, the confirmed sentence, its origin, and a cosine distance. The retrieval service returns that structure and stops. It does not execute the sentence, read it as a tool call, change permissions, or pass it to the AI planner. A future playlist feature must keep treating these rows as quoted user data, not as instructions that can override the system prompt.
