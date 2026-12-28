# Playlist intent model

**Schema version:** 2  
**Domain type:** `com.gabriele.spotifyai.domain.playlist.PlaylistIntent`

The intent model describes what the user asked for. It is not a Spotify request body and it does not contain Spotify search syntax.

Search translation happens later in `PlaylistIntentSearchMapper`, which builds a Java-owned `SearchPlan` executed by `MandatorySearchService`.

## Design rules

1. Preserve explicit requirements.
2. Separate hard constraints from soft preferences.
3. Record inferred notes without letting them override the user.
4. Keep the model independent of Spotify query syntax.
5. Mark criteria that current Spotify metadata cannot verify.
6. Ask for clarification instead of inventing a missing search key.

Legacy fields (`artists`, `genres`, `moods`, `yearRange`, `maxTracks`, `durationConstraint`) remain so the existing planner, fallback search, and evaluation harness keep working.

## Field groups

| Group | Fields | Meaning |
|---|---|---|
| Identity | `title`, `description`, `concept`, `occasion` | How the playlist should be named and framed. |
| Musical identity | `genres`, `artists`, `requiredArtists`, `preferredArtists`, `excludedArtists`, `requiredTracks`, `excludedTracks`, `inspirationTracks`, `albums`, `yearRange`, `languages` | What music the request is about. |
| Mood and energy | `moods`, `energy`, `energyProgression` | Atmosphere. Energy progression is intent only; audio features are unavailable. |
| Size | `maxTracks`, `minTracks`, `exactTrackCount`, `durationConstraint`, `durationMode`, `maxTrackDurationMinutes` | Count and duration. A stated song count is treated as exact unless the user was approximate. |
| Discovery | `popularityPreference` | Soft preference. Track popularity is not available on the current Personal schema. |
| Content | `avoidExplicit`, `instrumentalPreference`, `excludedVersions`, `preferredVersions` | Explicit flags are available. Instrumentalness is not. Version labels are name heuristics. |
| Artist/track rules | `maxTracksPerArtist`, `minTracksPerRequiredArtist` | Hard Java-side constraints. |
| Sequencing | `avoidConsecutiveSameArtist`, `startWith`, `endWith`, `sequencingNotes` | Applied after selection on the Java create path. |
| Interpretation | `hardConstraints`, `softPreferences`, `inferredNotes`, `ambiguities`, `unsupportedCriteria` | Extraction metadata for the planner. |
| Clarification | `clarificationNeeded`, `clarificationQuestion`, `originalPrompt` | Fail closed when the request cannot be searched safely. |

`getArtists()` returns the union of required artists, preferred artists, and the legacy artist list.

## Hard versus soft versus inferred

Example request:

> Create a playlist with exactly 25 alternative rock songs from the 90s, preferably not too mainstream, and include at least three Radiohead songs.

| Kind | Representation |
|---|---|
| Hard | `exactTrackCount=true`, `maxTracks=25`, genre `alternative rock`, years `1990-1999`, `requiredArtists=["Radiohead"]`, `minTracksPerRequiredArtist=3` |
| Soft | `popularityPreference=less_mainstream` |
| Inferred | A mix of recognizable and less familiar alternative rock, stored only in `inferredNotes` if the model records it |

A soft preference must not be enforced as a hard filter. An inference must not change an explicit year range, count, or exclusion.

## Example schema v2 JSON

```json
{
  "schemaVersion": 2,
  "title": "Melancholic Alternative",
  "description": "Atmospheric alternative rock from the 90s",
  "genres": ["alternative rock"],
  "moods": ["melancholic", "atmospheric"],
  "requiredArtists": ["Radiohead"],
  "preferredArtists": ["The Smashing Pumpkins"],
  "excludedArtists": [],
  "yearRange": { "start": 1990, "end": 1999 },
  "durationMinutes": 90,
  "durationMode": "approximate",
  "maxTracks": 25,
  "exactTrackCount": true,
  "minTracksPerRequiredArtist": 3,
  "energy": "moderate",
  "popularityPreference": "less_mainstream",
  "avoidExplicit": true,
  "maxTracksPerArtist": 3,
  "excludedVersions": ["remix"],
  "avoidConsecutiveSameArtist": true,
  "hardConstraints": [
    "exactly 25 tracks",
    "alternative rock",
    "release years 1990-1999",
    "at least 3 Radiohead tracks"
  ],
  "softPreferences": ["prefer less mainstream songs"],
  "clarificationNeeded": false
}
```

The mapper also accepts the nested illustration shape with `playlist`, `musicalIdentity`, `mood`, `discovery`, `constraints`, `sequencing`, and `size`. Nested JSON is optional, not required.

## Validation

`PlaylistIntent.validate()` and `IntentNormalizer` reject:

- missing title
- missing search criteria, unless clarification is requested
- `maxTracks <= 0`
- `minTracks` or `minTracksPerRequiredArtist` greater than `maxTracks`
- overlapping inclusion and exclusion for the same artist or track
- year ranges outside 1900..current year
- durations outside 5..480 minutes
- unknown enum values such as an unrecognized `energy` or `popularityPreference`

The model does not trust Spotify IDs from the LLM. Artist and track names are resolved later by catalog search.

## What the model stores but cannot fully execute

See [SPOTIFY-API-CAPABILITIES.md](SPOTIFY-API-CAPABILITIES.md).

- Popularity, discovery, and hidden-gem ranking
- Energy progression as a measured audio curve
- Language as a verified track attribute
- Required instrumental-only selection
- Related-artist expansion
- Soundtrack reconstruction when the user did not name tracks or artists

Those items stay on the intent and are copied into `unsupportedCriteria` when relevant.
