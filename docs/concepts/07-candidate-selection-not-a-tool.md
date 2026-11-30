# 07 — Candidate selection is an AI planning step, not a Spotify tool

**Prerequisites:** [02-three-ai-ports.md](02-three-ai-ports.md), [04-ai-tool-calling.md](04-ai-tool-calling.md).

---

## Two kinds of AI work

| Kind | Example | Touches Spotify? |
|------|---------|------------------|
| **Capability / side effect** | search, create playlist, add tracks | Yes |
| **Reasoning over data** | “which of these 40 tracks best match the prompt?” | No (data already in memory) |

Tools should map to **capabilities**. Ranking is **reasoning**.

---

## What we chose

Port: `AiCandidateSelectionPort`  
Adapter: `SpringAiCandidateSelectionAdapter`  
Prompt: `prompts/candidate-selection-v1.txt`  
Input DTO: compact `CandidateTrackView` (id, name, artist, album, durationMs, releaseYear)  
Output: `AiTrackSelectionProposal { selectedTrackIds: [...] }`  

Flow:

```text
Spotify candidates
  → compact views (cap ~40, dedupe)
  → LLM proposes ids
  → CandidateSelectionValidator
  → create playlist with accepted tracks
```

Documented in `docs/ARCHITECTURE.md` under **AI Candidate Selection**.

---

## Why not a tool named `select_tracks`?

A tool implies “something the agent can call as a capability,” often mixed into the same loop as create/add.

Problems with making selection a Spotify-facing tool:

1. Selection has **no Spotify side effect** — calling it a tool confuses the mental model  
2. Temptation to let it accept arbitrary ids “to select” without a clear candidate set  
3. Extra round-trips in the tool loop against iteration budget  

Internal port keeps retrieve / rank / mutate separate:

| Concern | Owner |
|---------|--------|
| Retrieve | `search_spotify_tracks` / Spotify |
| Rank | LLM via `AiCandidateSelectionPort` |
| Enforce | Java validator |
| Mutate | Spotify create/add |

---

## Compact candidates (token management)

Sending full Spotify JSON for 50+ tracks wastes tokens and can confuse the model.

`CandidateTrackView` includes only fields useful for judgment. Popularity may be omitted until reliably mapped.

`CandidateSelectionValidator.MAX_CANDIDATES_PRESENTED` (e.g. 40) caps context size.

---

## What we rejected

- Blindly dumping raw Spotify search payloads into the prompt  
- Trusting the model’s ranking without Java validation  
- Building an infinite search→select→search loop in this milestone (caps first; complexity later)

---

## Interview answer

> “Selection is reasoning over candidates we already fetched, so it’s an internal AI port with structured output—not a Spotify tool. Tools are reserved for side-effecting capabilities. Java still validates every id against the candidate set.”

---

## Where to look

- `application/port/out/AiCandidateSelectionPort.java`
- `application/dto/tool/CandidateTrackView.java`
- `application/service/CandidateSelectionValidator.java`
- `infrastructure/adapter/ai/SpringAiCandidateSelectionAdapter.java`
- `prompts/candidate-selection-v1.txt`
