# 08 — Java validation is authority; prompts are guidance

**Prerequisites:** [07-candidate-selection-not-a-tool.md](07-candidate-selection-not-a-tool.md), [06-tool-execution-context.md](06-tool-execution-context.md).

---

## The security mindset

Treat every LLM output as **hostile or confused**:

- It may invent track ids  
- It may paste URLs  
- It may ignore “return exactly N tracks”  
- It may duplicate ids  
- It may follow prompt-injection text inside the user prompt  

Therefore:

> **Prompts tell the model what we want. Java decides what we accept.**

Never say in an interview: “The prompt forbids X so we’re safe.”

---

## What is CandidateSelectionValidator?

An application component that takes:

- untrusted `AiTrackSelectionProposal`  
- the real candidate `List<Track>`  
- `requestedTrackCount`  

and returns `CandidateSelectionResult` with accepted tracks + counters (rejected unknown, duplicates, truncated, …).

### Track-count policy (deterministic)

| AI proposes | Java does |
|-------------|-----------|
| Id not in candidate set | Discard (`rejectedUnknown`) |
| Duplicate id | Keep first occurrence |
| More than requested | Truncate to max |
| Fewer than requested | Accept (candidates may be scarce) |
| Empty after cleanup | Caller uses round-robin fallback |
| URL-like / malformed id | Discard via `TrackId.parseUntrusted` |

Example from the product brief:

- Candidates `[A,B,C,D]`  
- AI returns `[A,C,X,C]`  
- Validated `[A,C]`

---

## Where else validation happens

| Boundary | What is checked |
|----------|-----------------|
| `TrackSearchCriteria` | No URLs; years sane; limit clamped |
| Create playlist tool | Name length; no URLs; one create per session |
| Add tracks tool | Session playlist id; candidate set; max ids; duplicates |
| Intent feasibility | Domain service validates intent makes sense |

Same philosophy everywhere: **untrusted in → validated domain out**.

---

## What we rejected

### Relying on structured output alone

Schema compliance ≠ semantic safety. A perfectly valid JSON array can still contain invented ids.

### Throwing away the whole request on one bad id

We **discard unknown ids** and continue with valid ones (unless nothing remains). That matches “safe degradation” without accepting poison ids.

### Silent over-delivery

If user asked for 20 and model returns 25, we truncate — we do not create a 25-track playlist “because the AI wanted it.”

---

## Interview answer

> “The candidate-selection prompt asks for only candidate ids, but that’s guidance. CandidateSelectionValidator intersects proposals with the session candidate set, dedupes, and enforces maxTracks. Unknown ids never reach Spotify.”

---

## Where to look

- `application/service/CandidateSelectionValidator.java`
- `application/dto/result/CandidateSelectionResult.java`
- `domain/playlist/TrackId.java` (`parseUntrusted`)
- Tests: `CandidateSelectionValidatorTest`, cases in `GeneratePlaylistServiceTest`
