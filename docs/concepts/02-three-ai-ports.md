# 02 — Three AI ports (not one mega `AiService`)

**Prerequisites:** [00-GLOSSARY.md](00-GLOSSARY.md), [01-hexagonal-architecture.md](01-hexagonal-architecture.md).

---

## Plain English problem

Talking to an LLM is not one job. In this product it is at least three different jobs:

1. **Understand** the user’s sentence → structured intent  
2. **Act** by requesting Spotify tools (search / create / add) in a loop  
3. **Choose** which of the found tracks belong on the playlist  

If you put all three behind one method like `ai.doEverything(prompt)`, you get:

- a ChatClient that always has dangerous tools registered  
- unclear failure modes (“AI failed” — which step?)  
- tests that cannot fake one step without faking all  

---

## What we chose

Three **outbound ports** in the application layer:

| Port | Method idea | Returns | Side effects? |
|------|-------------|---------|-----------------|
| `AiClientPort` | `extractIntent(prompt)` | `PlaylistIntent` | No Spotify writes |
| `AiPlannerPort` | `planPlaylist(...)` | `PlaylistPlanningResult` (candidates, maybe created playlist) | Yes, via tools |
| `AiCandidateSelectionPort` | `proposeSelection(...)` | `AiTrackSelectionProposal` (ids only) | No — ranking only |

Infrastructure adapters:

- Intent: `OpenAiAdapter` / intent extractor path  
- Planner: `SpringAiPlannerAdapter`  
- Selection: `SpringAiCandidateSelectionAdapter`  

Observability for selection uses `AiSelectionObservabilityPort` (metrics without Micrometer in the use case).

---

## What is a “port” again in this context?

A port is still just an **interface**. Example shape:

```java
public interface AiCandidateSelectionPort {
    AiTrackSelectionProposal proposeSelection(
        String prompt,
        PlaylistIntent intent,
        List<CandidateTrackView> candidates,
        int requestedTrackCount,
        String correlationId);
}
```

`GeneratePlaylistService` only knows this interface. It does not import Spring AI.

---

## Why separate intent from tools?

**Intent ChatClient has no tools registered.**

If intent extraction could call `add_tracks_to_playlist`, a confused model (or a prompt injection) might mutate Spotify while you only asked “what does the user want?”

Separating ports lets you configure:

- Intent call: structured JSON only, no tools  
- Planner call: exactly three allow-listed tools, max iterations, timeout  

That is a **security and clarity** decision, not just tidy packaging.

---

## Why selection is a third port (not part of the planner)

The planner’s job is **orchestration with side effects** (search/create/add).

Selection’s job is **judgment over data you already have**.

Different:

- prompts (`intent-extraction-v1` vs `tool-planning-v1` vs `candidate-selection-v1`)  
- output schemas  
- failure handling (selection failure → round-robin; planner circuit open → Java search fallback)  

See also [07-candidate-selection-not-a-tool.md](07-candidate-selection-not-a-tool.md).

---

## What we rejected

### One `AiService` / `GenericAiService`

A single class with `chat()`, `extract()`, `plan()`, `select()` and Spring AI types leaking upward.

**Why rejected:** Application layer would learn ChatClient; swapping Groq ↔ another provider becomes a rewrite of use cases; ArchUnit would fail or you’d weaken the rules.

### Letting the planner also “secretly” select without a named step

Possible, but then validation and metrics blur. An explicit port makes the preferred path obvious in `GeneratePlaylistService`.

---

## How it looks in the generate flow

```text
prompt
  → AiClientPort.extractIntent          // understand
  → AiPlannerPort.planPlaylist          // search (± create/add)
  → if playlist already created+filled by tools → done
  → else AiCandidateSelectionPort       // choose ids
  → CandidateSelectionValidator         // Java authority
  → SpotifyClientPort.createPlaylist    // mutate
```

---

## Interview answer

> “We inverted dependencies for AI the same way as for Spotify. Use cases depend on three ports: intent extraction, tool planning, and candidate selection. Each has its own adapter and prompt. Intent never gets mutation tools. That keeps the blast radius small and tests deterministic with mocks.”

---

## Where to look

| Piece | Location |
|-------|----------|
| Ports | `application/port/out/Ai*Port.java` |
| Orchestration | `GeneratePlaylistService` |
| Adapters | `infrastructure/adapter/ai/` |
