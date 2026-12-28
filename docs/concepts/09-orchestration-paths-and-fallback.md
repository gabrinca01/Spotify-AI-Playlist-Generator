# 09 — Orchestration paths and fallbacks

**Prerequisites:** [04](04-ai-tool-calling.md), [07](07-candidate-selection-not-a-tool.md), [08](08-java-validation-authority.md).

---

## What “orchestration” means

**Orchestration** = the use case deciding **which steps run in which order**, and what happens when a step fails.

Here the conductor is mainly `GeneratePlaylistService`.

It is **not** an unrestricted agent loop. Caps and fallbacks are explicit.

---

## The generation path

There is one playlist-generation pipeline:

```text
intent
  → Java SearchPlan
  → MandatorySearchService executes every mandatory search
  → bounded Java expansion if the filtered pool is short
  → hard filters and deduplication
  → AI candidate selection
  → Java validation
  → SpotifyClientPort.createPlaylist
```

If AI selection throws or validates to empty:

```text
filtered candidates → PlaylistCompositionService.selectRoundRobin → createPlaylist
```

Round-robin picks fairly across artists for diversity, up to `maxTracks`.

The planner no longer creates or fills the playlist during generation.

---

## What we do **not** do

| Behavior | Why avoided |
|----------|-------------|
| Create succeeded, add failed → silently Java-fill tracks | Hides failure; prefer validation error |
| Infinite search → select → search again | Respect max iterations / timeout; deferred complexity |
| Fallback that skips candidate trust rules | Security must be identical on all paths |

---

## Zero candidates

If no tracks were found at all → validation/business error like “No Spotify tracks found…” — you cannot invent songs.

---

## Interview answer

> “GeneratePlaylistService supports a tools-completed path, an AI-selection path after search, and a round-robin fallback. All paths share the same invariants: authenticated user, track limits, and candidate trust. We fail create-without-add instead of silently patching.”

---

## Where to look

- `application/service/GeneratePlaylistService.java` (`selectTracks`, main `generate` flow)
- `domain/service/PlaylistCompositionService.java`
- `docs/ARCHITECTURE.md` sequence diagrams A/B
- `GeneratePlaylistServiceTest`
