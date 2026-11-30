# 03 — PlaylistIntent vs search criteria (no duplicate “AI intent” types)

**Prerequisites:** [00-GLOSSARY.md](00-GLOSSARY.md).

---

## Plain English

When a user says:

> “Make a 20-track 80s rock mix with Queen and some deep cuts”

your system must represent that request **once**, clearly.

Separately, when searching Spotify you often run **several** lookups:

1. artist Queen + year 1980–1989  
2. genre rock + year 1980–1989  
3. …

Those are not the same concept. Confusing them creates duplicate classes and bugs.

---

## Vocabulary

### PlaylistIntent

A **domain** object: the high-level playlist request after AI extraction and validation.

Typical fields (conceptually): title, description, artists, genres, year range, max tracks, mood-ish hints if present.

It answers: *“What playlist did the user ask for?”*

File idea: `domain/playlist/PlaylistIntent.java`

### TrackSearchCriteria

A **domain** object: one catalog search after Java validation.

Fields like: artist, track name, album, genre, yearFrom, yearTo, limit.

It answers: *“What exactly should we ask Spotify’s search API this time?”*

It **rejects** dangerous input (e.g. URLs / API paths) and clamps limits.

### TrackSearchToolRequest

An **application DTO**: raw arguments the LLM proposed for the search tool.

Untrusted. Must be mapped → `TrackSearchCriteria` before hitting Spotify.

---

## What we chose

| Type | Layer | Trust | Role |
|------|-------|-------|------|
| `PlaylistIntent` | Domain | After structured extraction + validation | Whole request |
| `TrackSearchToolRequest` | Application DTO | Untrusted LLM | Tool args |
| `TrackSearchCriteria` | Domain | Trusted after validation | One search |

**We did not invent** parallel types like `AiPlaylistIntent`, `SearchIntent`, `ToolIntent` that all mean “the ask.”

That avoids questions like: “Which intent is the source of truth?”

---

## What we rejected

### Replacing PlaylistIntent with tool arguments only

Then you lose a stable place for title, maxTracks, feasibility checks (`PlaylistCompositionService.validateIntentFeasibility`), and audit/history.

### One mega object used for both “user wish” and “HTTP search”

Then every search would carry playlist title/description noise, and every intent would look like a Spotify query string.

---

## How they connect

```text
User prompt
    → AiClientPort → PlaylistIntent
    → AiPlannerPort may call search_spotify_tracks many times
         each call: TrackSearchToolRequest → TrackSearchCriteria → Spotify
    → candidates accumulate
    → selection / create uses PlaylistIntent.maxTracks and title
```

Mapper: `PlaylistIntentSearchMapper` helps build deterministic fallback searches from intent when the AI planner cannot complete.

---

## Interview answer

> “PlaylistIntent is the semantic playlist request. TrackSearchCriteria is one validated Spotify lookup. LLM tool args are a third, untrusted shape. We map up in trust; we don’t duplicate intent models.”

---

## Where to look

- `domain/playlist/PlaylistIntent.java`
- `domain/playlist/TrackSearchCriteria.java`
- `application/dto/tool/TrackSearchToolRequest.java`
- `application/tool/PlaylistIntentSearchMapper.java`
- `prompts/intent-extraction-v1.txt`
