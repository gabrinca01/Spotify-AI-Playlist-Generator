# Preference retrieval evaluation

Production-readiness (timeouts, typed outcomes, strategy versioning, observability, opt-in latency benchmarks) is documented in [PRODUCTION-READINESS.md](PRODUCTION-READINESS.md). Milestone 5 abstention thresholds remain experimental and are not production defaults.

Two different checks exist. They are not interchangeable.

## Contract tests

`mvn test` uses deterministic vectors. Those tests prove the search executes, orders known cosine distances, keeps each user inside the SQL predicate, hides memories that are not confirmed and indexed, and honors the limit. The fake embedding adapter is not semantically meaningful, so those tests do not report Precision, Recall, MRR, or nDCG as quality scores.

## Semantic-quality evaluation

Quality is measured on `eval/datasets/preference-retrieval-v1.json`. The file is synthetic preference text and labelled queries. It contains no Spotify track, artist, album, playlist, catalogue, or listening-history data. Version `v1` has 24 cases covering paraphrase, mood, genre, explicit restrictions, mixed relevance, and unrelated distractors. One case has no relevant memory, so the metrics can leave that query out of the average.

The runner calls `IndexPreferenceMemoryService` and `SearchPreferenceMemoriesService` against a temporary pgvector database. Each labelled case is its own corpus. The same sentence can be relevant for one query and irrelevant for another, so the cases are not one shared user profile. Before each query the runner deletes that evaluation user's memories. The embedding foreign key deletes their vectors with them. It then counts that user's confirmed memories and the indexed embeddings for the selected model and dimension. The count has to match the current case. A missing embedding, a different model, or a different dimension fails the run before any score is recorded. The search then sees only the current case. A hit that is not one of that case's memories fails the run instead of being scored. The user row is deleted before the process exits. No other user's rows are read or updated. The container is discarded. Retrieved sentences are scored as labelled data and are not sent to the playlist planner. Reports contain dataset labels, grades, and queries. They do not contain preference text, vectors, or API keys.

This path is opt-in. Ollama does not need an OpenAI key. Chat stays on Groq.

Install [Ollama](https://ollama.com), then pull the local embedding model and leave the server running. The default listen address is `http://localhost:11434`.

```text
ollama pull bge-m3
```

`bge-m3` returns 1024-dimensional vectors. The evaluation stores that length and searches only rows with the same model and the same length.

```text
PREFERENCE_RETRIEVAL_EVAL_ENABLED=true
PREFERENCE_EMBEDDING_PROVIDER=ollama
PREFERENCE_EMBEDDING_MODEL=bge-m3
PREFERENCE_EMBEDDING_DIMENSIONS=1024
PREFERENCE_EMBEDDING_BASE_URL=http://localhost:11434
mvn -Pretrieval-eval test-compile exec:java
```

OpenAI remains available by leaving the provider as `openai` and setting `OPENAI_EMBEDDING_API_KEY` to a key that is different from the Groq chat key. That path still uses `text-embedding-3-small` and 1536 dimensions.

`preference-retrieval-v1.json` is the original baseline and is left unchanged. `preference-retrieval-v2.json` is a larger corpus: each case has its own 24 synthetic memories, including hard negatives and several queries that have no relevant music preference. Cases are marked `calibration` or `validation`. The cutoff is chosen only from calibration distances and then scored on validation. Validation scores are not used to pick it. The public search API still returns at most 10 matches. This run asks the database for the whole case, up to 50, and does not apply a production cutoff, so the report can compare cutoffs afterwards. Cosine distance is not a probability. A cutoff is specific to `bge-m3` and must be recalibrated for another model. Nothing in that report is written into `app.preferences.retrieval.max-cosine-distance`.

```text
PREFERENCE_RETRIEVAL_EVAL_ENABLED=true
PREFERENCE_EMBEDDING_PROVIDER=ollama
PREFERENCE_EMBEDDING_MODEL=bge-m3
PREFERENCE_EMBEDDING_DIMENSIONS=1024
PREFERENCE_EMBEDDING_BASE_URL=http://localhost:11434
PREFERENCE_RETRIEVAL_EVAL_DATASET=eval/datasets/preference-retrieval-v2.json
mvn -Pretrieval-eval test-compile exec:java
```

Docker is required because the database is a temporary pgvector container. If the flag is off, or the selected provider is not usable, the program explains why and exits before creating an embedding client. `mvn test` does not run this program and does not call Ollama or OpenAI. A scripted ranking used to test the metric code sets `semanticVectors` to false and is not a quality result. A live Ollama or OpenAI run sets it to true and records the model id and the vector length that came back. `semanticVectors` means a real provider was selected. `completed` is true only when every attempted case was scored. A failed case is counted as failed, not as scored.

Reports are written under `target/eval-reports/` as JSON and Markdown. They include the dataset version, the embedding provider and model, the dimensions, whether real embeddings were used, Precision@3, Precision@5, Recall@3, Recall@5, MRR, nDCG@3, nDCG@5, and average, median, and p95 query latency. Query latency does not include indexing.

## Metric conventions

A grade of 0 is irrelevant. Grades 1, 2, and 3 are relevant. Precision@K divides the relevant hits in the top K by K, so a short list is not given a smaller denominator. An empty list scores 0 when the query has a relevant label. Recall@K divides the distinct relevant hits by the number of relevant labels. A repeated memory id counts once: a later copy does not raise precision or recall, and it adds no nDCG gain. MRR is `1 / rank` of the first relevant hit, or 0 when none is returned. nDCG uses gain `2^grade - 1` and discounts by `log2(rank + 1)`. A retrieved id with no label counts as grade 0.

When a query has no relevant label, precision, recall, MRR, and nDCG are undefined. They are omitted from the average rather than counted as 0 or 1. The median of an even number of latencies is the mean of the two central values. p95 is the nearest-rank value: sort ascending and take the sample at `ceil(0.95 * n)`.

## Cross-encoder experiment

Ollama's `/api/embed` route returns a vector. It does not score a query and a preference together, and cosine similarity of two `bge-m3` vectors is not a cross-encoder. The experimental reranker is a separate local process.

The model is `BAAI/bge-reranker-v2-m3`, a sequence-classification cross-encoder. It reads the query and one preference in the same input and returns a relevance logit. A higher logit is more relevant. The logit can be negative or greater than 1. It is not a probability, and this experiment does not apply a sigmoid.

The runtime is [llama.cpp](https://github.com/ggml-org/llama.cpp) `llama-server` with `--reranking`, bound to `127.0.0.1` on port `11435` so it does not collide with Ollama on `11434`. A Q8 GGUF of the 568M model is about 600 MB and is the practical Windows build. Do not publish the port. The adapter sends `top_n` equal to the batch size and never sends a negative `top_n`.

On Windows, use a llama.cpp release that includes `llama-server.exe`, download a GGUF such as `bge-reranker-v2-m3-q8_0.gguf`, and start it beside Ollama:

```text
llama-server.exe -m bge-reranker-v2-m3-q8_0.gguf --reranking --host 127.0.0.1 --port 11435
```

Leave Ollama running with `bge-m3` for candidate retrieval. Then opt in. This does not change production search and does not set a cosine cutoff.

```text
PREFERENCE_RETRIEVAL_EVAL_ENABLED=true
PREFERENCE_EMBEDDING_PROVIDER=ollama
PREFERENCE_EMBEDDING_MODEL=bge-m3
PREFERENCE_EMBEDDING_DIMENSIONS=1024
PREFERENCE_EMBEDDING_BASE_URL=http://localhost:11434
PREFERENCE_RETRIEVAL_EVAL_DATASET=eval/datasets/preference-retrieval-v2.json
PREFERENCE_RERANK_ENABLED=true
PREFERENCE_RERANK_BASE_URL=http://127.0.0.1:11435
PREFERENCE_RERANK_MODEL=bge-reranker-v2-m3
PREFERENCE_RERANK_BATCH_SIZE=8
PREFERENCE_RERANK_TIMEOUT=60s
PREFERENCE_RERANK_CANDIDATE_LIMIT=24
mvn -Pretrieval-eval test-compile exec:java
```

The runner still retrieves the whole case. If that set is larger than `PREFERENCE_RERANK_CANDIDATE_LIMIT`, the comparison keeps every retrieved candidate so the baseline and the reranker are scored on the same ids. A missing score fails that case instead of dropping the memory. The report is `target/eval-reports/rerank-comparison.json` and `.md`. The existing retrieval and distance-calibration files are still written and are not replaced.

The comparison has three strategies. Baseline is BGE-M3 order with no cutoff. Distance uses the already observed candidates 0.167 and 0.3819, which stay out of `app.preferences.retrieval.max-cosine-distance`. Rerank reorders the same candidates by the cross-encoder score. Score floors are chosen only on the calibration split and then measured on validation. A floor keeps a candidate when its score is greater than or equal to the floor. Nothing in that report is a production threshold.

`mvn test` does not start llama-server, Ollama, or OpenAI. The adapter tests use a mock HTTP server. `app.preferences.rerank.enabled` defaults to false.

## Dataset v3 and abstention research

`preference-retrieval-v3.json` has 120 independent cases, 24 memories each, and three frozen splits: 60 calibration, 30 validation, 30 test. Categories are paraphrase (20), mood (15), genre (15), restriction (15), ambiguous (15), hard-negative (20), unrelated (20). Hard-negative and unrelated cases are no-match: every memory is grade 0. Positive cases have at least one relevant memory. Splits never reshuffle. v1 and v2 stay unchanged.

Milestone 5 compares abstention strategies on the same BGE-M3 candidates (and the same cross-encoder scores when reranking is enabled):

- BGE-M3 baseline without abstention
- Existing cosine thresholds 0.167 and 0.3819
- Best calibrated cosine threshold (calibration only)
- Top-1 / Top-2 embedding distance margin `(d2 - d1)`
- Combined embedding rule `d1 <= Td` and `(d2 - d1) >= Tm`
- Cross-encoder order without abstention
- Cross-encoder score-floor abstention
- Cross-encoder top-1 / top-2 score margin
- Combined embedding + reranker `d1 <= Td` and `s1 >= Ts`

Parameters are chosen on calibration only, then frozen for validation and test. Reranker scores remain raw logits. No production threshold is written.

```text
PREFERENCE_RETRIEVAL_EVAL_ENABLED=true
PREFERENCE_EMBEDDING_PROVIDER=ollama
PREFERENCE_EMBEDDING_MODEL=bge-m3
PREFERENCE_EMBEDDING_DIMENSIONS=1024
PREFERENCE_EMBEDDING_BASE_URL=http://localhost:11434
PREFERENCE_RETRIEVAL_EVAL_DATASET=eval/datasets/preference-retrieval-v3.json
PREFERENCE_RERANK_ENABLED=true
PREFERENCE_RERANK_BASE_URL=http://127.0.0.1:11435
PREFERENCE_RERANK_MODEL=bge-reranker-v2-m3
PREFERENCE_RERANK_BATCH_SIZE=8
PREFERENCE_RERANK_TIMEOUT=60s
PREFERENCE_RERANK_CANDIDATE_LIMIT=24
mvn -Pretrieval-eval test-compile exec:java
```

Reports land in `target/eval-reports/` and, for v3 abstention, also in `eval/reports/preference-retrieval-v3.json` and `.md`.

### v3 live results (Ollama bge-m3 + llama.cpp bge-reranker-v2-m3)

Completed on 2026-12-03. 120 cases, 80 labelled / 40 no-match, 0 failed. Candidate sets matched. Parameters frozen after calibration.

Held-out **test** trade-offs (ranking metrics average over positive queries; rejected positives score 0):

| Strategy | P@5 | R@5 | nDCG@5 | FA | FR | Coverage |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| BGE-M3 baseline | 0.6700 | 0.7425 | 0.7589 | 1.00 | 0.00 | 1.00 |
| Cosine strict 0.167 | 0.0600 | 0.0675 | 0.1515 | 0.00 | 0.75 | 0.17 |
| Cosine wide 0.3819 | 0.6500 | 0.7200 | 0.7495 | 0.20 | 0.00 | 0.73 |
| Calibrated cosine 0.2435 | 0.3100 | 0.3375 | 0.4913 | 0.00 | 0.20 | 0.53 |
| Embedding margin | 0.0500 | 0.0625 | 0.0827 | 0.10 | 0.90 | 0.10 |
| Combined embedding | 0.5400 | 0.5925 | 0.6900 | 0.10 | 0.00 | 0.70 |
| Rerank, no abstention | 0.7200 | 0.7975 | 0.7710 | 1.00 | 0.00 | 1.00 |
| Rerank score floor | 0.5400 | 0.6000 | 0.6637 | 0.00 | 0.00 | 0.67 |
| Rerank score margin | 0.0000 | 0.0000 | 0.0000 | 0.00 | 1.00 | 0.00 |
| Combined embedding + rerank | 0.6600 | 0.7300 | 0.7354 | 0.00 | 0.00 | 0.67 |

Interpretation: unthresholded retrieval and unthresholded reranking always accept no-match queries. Pure margins are too brittle. The strongest held-out abstention on this run is **combined embedding + reranker** (`d1 <= 0.35` and `s1 >= -3.0539`), with **rerank score-floor** (`s1 >= -1.3442`) close behind. Both kept test false-accept and false-reject at 0 while covering about two thirds of queries (all positives, no no-matches). That is encouraging for a future opt-in integration, but scores are still raw logits, the floor is model-specific, and production search remains unchanged until a separate integration milestone reviews latency, UX, and recalibration.
