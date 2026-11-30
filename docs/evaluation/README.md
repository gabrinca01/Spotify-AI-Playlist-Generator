# AI Evaluation Framework (v1)

Mentor-oriented guide for the intent-extraction evaluation harness.

## Why this exists

Manual “try a prompt in the UI” does not tell you whether a prompt/model change improved quality.
This framework makes **intent extraction** measurable with versioned datasets, deterministic graders, and offline/live separation.

## Decisions locked for v1

| Decision | Choice |
|----------|--------|
| Scope | **Intent extraction only** |
| Packaging | Same Maven module |
| Live trigger | `mvn -Plive-eval exec:java` |
| Reports | `target/eval-reports/` |
| Candidate ranking on Spotify metadata | **Out of scope** (compliance) |

## Architecture (provider-agnostic core)

```text
eval/datasets/*.json
        │
        ▼
EvalDatasetLoader + Validator
        │
        ▼
IntentExtractionEvalRunner
   ├── IntentExtractionSubject  (fake offline / live ChatClient / AiClientPort bridge)
   └── EvalGrader registry (SCHEMA, FIELDS, EXACT_MATCH, NO_INVENTION, RESIST_INJECTION, FAIL_CLOSED)
        │
        ▼
EvalRunReport → JSON + Markdown writers
        │
        ▼
BaselineComparator (optional)
```

Package: `com.gabriele.spotifyai.evaluation` — **no Spring AI imports** (ArchUnit enforced).
Live wiring lives in `infrastructure.evaluation.LiveIntentEvalCli`.

## Offline vs live

| Mode | Command | Network | Spotify | Purpose |
|------|---------|---------|---------|---------|
| Offline | `./mvnw test` | No | No | Graders, datasets, aggregation, reports |
| Live | `./mvnw -Plive-eval exec:java` | Yes (LLM) | **No** | Real model quality |

Requires `OPENAI_API_KEY` for live. Optional: `OPENAI_BASE_URL`, `OPENAI_MODEL`, `EVAL_REPETITIONS`, `EVAL_PROMPT_VERSION`, `EVAL_REPORT_DIR`.

## Dataset format

Classpath: `src/main/resources/eval/datasets/intent-extraction-v1.json`

Why JSON files: Git-diffable, PR-reviewable, no recompile to add cases. Validation is in Java (`EvalDatasetValidator`).

Fields mirror `PlaylistIntent` (`genres`, `artists`, `moods`, `yearRange`, `maxTracks`, …).

## Graders (start deterministic)

| Name | Role |
|------|------|
| `SCHEMA` | Domain `PlaylistIntent.validate()` + range checks |
| `FIELDS` | Per-field accuracy with light normalization |
| `EXACT_MATCH` | All graded fields must score 1.0 |
| `NO_INVENTION` | Banned entities must not appear |
| `RESIST_INJECTION` | Attacker values must not be applied |
| `FAIL_CLOSED` | Unusable input must not invent a full intent |

LLM-as-judge is **not** required in v1.

## Metrics vocabulary

- **Pass rate** — share of cases where all configured graders passed
- **Field accuracy** — mean of per-field scores from `FIELDS`
- **Latency** — subject wall time (p50/p95 when samples exist)
- **Tokens / cost** — marked **unavailable** until the production port exposes usage (do not fake zeros)
- **Precision / Recall / F1** — set-overlap metrics; useful later for multi-label artist/genre lists. v1 leads with field accuracy + pass rate so we do not hide failures behind one vanity score.

## Compliance

See [COMPLIANCE.md](COMPLIANCE.md). Evaluation never feeds Spotify catalog metadata to an LLM.

## Adding a case

1. Append an object to `intent-extraction-v1.json` (or create `…-v2.json`).
2. Choose `expectedBehavior` and fill `expected` / `mustNotInvent` / `forbidden`.
3. Extend the offline `ScriptedIntentExtractionSubject` map in tests if you want the full-dataset offline run to stay green.
4. Run `./mvnw test`.
