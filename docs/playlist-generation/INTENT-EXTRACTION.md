# Intent extraction

**Prompt version:** `v2`  
**Templates:**

- `src/main/resources/prompts/intent-extraction-v2.txt`
- `src/main/resources/prompts/tool-planning-v2.txt`
- `src/main/resources/prompts/candidate-selection-v2.txt`

Production `app.ai.prompt-version` is `v2`. Tests keep `v1` so existing prompt-loading tests remain stable. Both versions stay on the classpath.

## Flow

```
User request
  → Groq structured extraction (schema v2)
  → StructuredOutputMapper (v1 or v2 JSON)
  → IntentNormalizer
  → PlaylistIntent.validate()
  → clarification fail-closed, or planner
```

The LLM is not trusted. Mapping clamps track counts, rejects unknown enums, normalizes lists, and derives hard-constraint summaries.

## Prompt behavior

The v2 extraction prompt asks the model to:

- extract every explicit requirement
- distinguish hard constraints from soft preferences
- keep mood combinations instead of collapsing them
- treat "something like X" as inspiration unless the user asked to include X
- convert decades and spoken durations into numbers
- preserve contradictions in `ambiguities`
- avoid inventing artists, tracks, albums, genres, years, or Spotify IDs
- ask for clarification only when the request cannot be searched safely

Examples the single prompt is meant to cover:

- "Give me something sad but energetic."
- "Make a 60-minute playlist with no more than two songs per artist."
- "Something like The Strokes, but less commercial."
- "Use these three songs as inspiration, but don't include them in the playlist."
- "Something like my favorite band." → clarification, because listening-history scopes are not requested.

## Normalization

| Input | Normalized result |
|---|---|
| Duplicate genre/artist strings | First occurrence kept, case-insensitive |
| `90s` | `yearRange` 1990-1999, expected from extraction |
| `an hour and a half` | `durationMinutes=90` |
| `no more than 3 songs per artist` | `maxTracksPerArtist=3` |
| `don't include remixes` | `excludedVersions` contains `remix` |
| stated song count without approximate language | `exactTrackCount=true` |
| popularity / energy progression / language / required instrumental | copied to `unsupportedCriteria` |

Artist identity is not resolved during extraction. "Beatles" and "The Beatles" are kept as the user wrote them and resolved later by Spotify artist search.

## Clarification

The generator fails closed when `clarificationNeeded=true`. It returns the clarification question as a validation error and does not start Spotify search.

Clarification is reserved for requests that lack a searchable anchor, for example:

- "Something like my favorite band"
- "Play some old music" with no genre, artist, or other criterion

The system does **not** ask a question when a conservative default is enough:

- "chill playlist" can proceed as a mood search
- "classic rock" can proceed as a genre search
- missing track count defaults to 10 with `exactTrackCount=false`

The original prompt is stored on the intent so later planning still sees the user's wording.

## Search and selection context

Intent extraction remains an AI responsibility. After normalization, Java builds and executes the search plan. The candidate selector receives the filtered candidate pool plus intent fields such as required/preferred artists, exclusions, languages, excluded versions, year range, and exact-count flags.

The planner is not used to choose mandatory searches or to create the playlist during generation. Optional AI search expansion is deferred.

## Testing

Deterministic tests cover mapping, normalization, validation, clarification, and exact-count refusal. They do not call Groq or Spotify.

Live extraction quality is measured separately:

```
mvn -Plive-eval exec:java
```

That command is not part of `mvn test`. The default live dataset is `eval/datasets/intent-extraction-v2.json` (40+ cases). Override with `EVAL_DATASET` and `EVAL_PROMPT_VERSION` if needed.
