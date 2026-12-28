# Preference retrieval performance benchmark

## Historical Milestone 6 record

Live measurements were **not** captured in the Milestone 6 automation pass because local Ollama (`http://localhost:11434`) did not respond within the health probe timeout. llama.cpp was also unavailable.

That skipped run remains the historical provenance for Milestone 6:

```json
{
  "status": "NOT_EXECUTED",
  "notes": "Live run skipped: Ollama was unreachable during Milestone 6 completion."
}
```

The opt-in harness is implemented and gated:

```text
PREFERENCE_RETRIEVAL_BENCHMARK_ENABLED=true
PREFERENCE_EMBEDDING_PROVIDER=ollama
PREFERENCE_EMBEDDING_MODEL=bge-m3
PREFERENCE_EMBEDDING_DIMENSIONS=1024
PREFERENCE_RERANK_ENABLED=true
mvn -Pretrieval-benchmark test-compile exec:java
```

Reports are written to:

- `target/eval-reports/preference-retrieval-benchmark.json`
- `target/eval-reports/preference-retrieval-benchmark.md`

Ordinary `mvn test` does not run this harness.

## Milestone 6.1 live measurements

Executed at: `2026-12-20T14:01:04.821899200Z`

These are measured results from the existing harness. They are not SLAs.

### Environment

| Item | Value |
|---|---|
| OS | Windows 11 10.0 |
| CPU | Intel i7-1165G7, 4 cores / 8 threads |
| RAM | 23.7 GB |
| Java | 21.0.8 |
| JVM heap cap reported by harness | 1048 MB |
| Ollama | 0.40.22 |
| Embedding model | `bge-m3`, 1024 dimensions |
| Reranker | llama.cpp `llama-server --reranking` on `127.0.0.1:11435`, `bge-reranker-v2-m3` Q4_K_M |
| PostgreSQL | 16.16, `pgvector/pgvector:0.8.7-pg16-bookworm` |
| Database used by the harness | Isolated Testcontainers instance on the same machine |
| Co-location | Ollama, llama.cpp, and PostgreSQL ran on the same machine |
| Dataset | Synthetic preference text only. Spotify catalogue data was never embedded. |

Warm-up requests: 5, discarded. Sequential measured requests: 100 for embedding-only. Sequential rerank configurations used 50 measured requests. Concurrency measured requests per level: 100.

Configuration C (`embedding-reranker-abstention-v1` with experimental thresholds) was **skipped**. Startup requires explicit `max-distance-for-abstention` and `min-rerank-score`. Those production values remain blank. Milestone 5 numbers were not inserted. Ranking-cost rows below used operator-only wide acceptance (`distance<=2`, `score>=-1e9`) so latency reflects rerank work rather than a chosen production cutoff.

Reranker sanity scores from the live run: workout `2.6106624603271484`, reading `-10.431929588317871`. A later probe after the resilience cycle returned workout `2.5864882469177246` and reading `-10.052201271057129`. Scores are raw logits, not probabilities. The more relevant candidate scored higher in both probes.

### Configuration latency

| Config | Candidates | success | failures | mean | p50 | p95 | p99 | min | max |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| A-embedding-only | 24 | 100 | 0 | 201.53 | 182.44 | 314.58 | 419.38 | 124.75 | 477.26 |
| B-embedding-rerank-all-5 | 5 | 50 | 0 | 577.73 | 564.86 | 682.56 | 745.75 | 455.77 | 783.55 |
| B-embedding-rerank-all-10 | 10 | 50 | 0 | 695.21 | 662.60 | 927.61 | 938.68 | 556.49 | 939.65 |
| B-embedding-rerank-all-24 | 24 | 50 | 0 | 589.43 | 582.64 | 696.24 | 740.30 | 491.51 | 744.86 |

#### Stage breakdown (mean ms)

| Config | Embedding | Vector search | Rerank | Abstention |
|---|---:|---:|---:|---:|
| A-embedding-only | 158.61 | 42.44 | 0.00 | 0.02 |
| B-embedding-rerank-all-5 | 175.97 | 53.19 | 348.05 | 0.06 |
| B-embedding-rerank-all-10 | 184.73 | 56.72 | 453.30 | 0.07 |
| B-embedding-rerank-all-24 | 160.14 | 46.31 | 382.56 | 0.10 |

### Concurrency

| Strategy | Concurrency | success | failures | Throughput/s | Timeout rate | Error rate | mean | p50 | p95 | p99 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| embedding-only-v1 | 1 | 100 | 0 | 5.16 | 0.00 | 0.00 | 193.69 | 182.61 | 291.86 | 302.38 |
| embedding-only-v1 | 5 | 100 | 0 | 7.98 | 0.00 | 0.00 | 611.25 | 604.79 | 751.32 | 812.27 |
| embedding-only-v1 | 10 | 100 | 0 | 7.72 | 0.00 | 0.00 | 1251.15 | 1276.96 | 1486.13 | 1644.51 |
| embedding-reranker-ranking-cost | 1 | 100 | 0 | 1.70 | 0.00 | 0.00 | 588.02 | 584.11 | 652.84 | 697.32 |
| embedding-reranker-ranking-cost | 5 | 100 | 0 | 2.27 | 0.00 | 0.00 | 2151.71 | 2181.06 | 2463.16 | 2532.38 |
| embedding-reranker-ranking-cost | 10 | 100 | 0 | 2.31 | 0.00 | 0.00 | 4174.23 | 4276.18 | 4588.43 | 4735.56 |

#### Concurrent stage breakdown (mean ms)

| Strategy | Concurrency | Embedding | Vector search | Rerank |
|---|---:|---:|---:|---:|
| embedding-only-v1 | 1 | 153.17 | 40.22 | 0.00 |
| embedding-only-v1 | 5 | 544.56 | 66.39 | 0.00 |
| embedding-only-v1 | 10 | 1173.26 | 77.56 | 0.00 |
| embedding-reranker-ranking-cost | 1 | 165.34 | 41.37 | 381.05 |
| embedding-reranker-ranking-cost | 5 | 256.31 | 76.48 | 1818.59 |
| embedding-reranker-ranking-cost | 10 | 390.80 | 88.61 | 3694.21 |

## Provisional targets versus measured p95

These ceilings are provisional engineering targets, not proven SLAs.

| Path | Provisional p95 | Sequential p95 | Concurrency 1 p95 | Concurrency 5 p95 | Concurrency 10 p95 |
|---|---:|---:|---:|---:|---:|
| embedding-only-v1 | ≤ 500 ms | 314.58 ms, met | 291.86 ms, met | 751.32 ms, missed | 1486.13 ms, missed |
| experimental rerank path | ≤ 2000 ms | 682.56–927.61 ms, met | 652.84 ms, met | 2463.16 ms, missed | 4588.43 ms, missed |

## Interpretation

- Sequential embedding-only retrieval met the provisional 500 ms p95 target. Sequential ranking-cost rerank met the provisional 2000 ms p95 target.
- Both paths missed the provisional p95 target at concurrency 5 and 10.
- Throughput rose from concurrency 1 to 5, then plateaued. Error rate stayed 0 at every measured level.
- Embedding-only under load was bounded by Ollama: mean embedding latency rose from 153 ms at concurrency 1 to 545 ms at 5 and 1173 ms at 10. Vector search stayed under 90 ms mean.
- Ranking-cost under load was bounded by llama.cpp: mean rerank latency rose from 381 ms at concurrency 1 to 1819 ms at 5 and 3694 ms at 10.
- The current architecture is suitable for low-concurrency interactive retrieval on this machine. These measurements do not justify a production concurrency limit.
- The harness measures embedding, vector search, rerank, end-to-end latency, throughput, and error rate independently. It constructs adapters directly, so Resilience4j circuit breakers were verified in a separate live application probe.

## What the harness measures

Configurations:

- A. embedding-only-v1
- B. embedding + rerank (candidate limits 5 / 10 / 24), acceptance wide enough to keep scores
- C. embedding + rerank + experimental abstention (explicit thresholds only). Skipped in this live run.

Concurrency: 1 / 5 / 10 workers.

Stage timers come from `PreferenceRetrievalResult.RetrievalTiming` at the application service boundary: embedding, vector search, rerank, abstention, total.

Milestone 5 reported ~129 ms median for an evaluation query path; that figure is **not** treated here as end-to-end production retrieval latency.
