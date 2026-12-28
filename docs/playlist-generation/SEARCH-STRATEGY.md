# Search strategy

Spotify `GET /search` returns at most 10 items per page. One query is not enough for multi-artist, multi-genre, required-track, album, language, or inspiration requests.

Java owns search planning and execution. `PlaylistIntentSearchMapper` builds a `SearchPlan` from the normalized intent. `MandatorySearchService` executes every mandatory step before candidate selection. The planner no longer decides which searches run, and generation no longer creates playlists through planner tools.

## Pipeline

```text
Intent extraction
  → Java search planning
  → Java search execution
  → Deduplication and hard filtering
  → AI candidate selection
  → Java validation
  → Java playlist creation and population
```

## Translation

`PlaylistIntent` stays semantic. The mapper emits `SearchPlanStep` values with `TrackSearchToolRequest` criteria. `SearchCriteriaFactory` validates those values into `TrackSearchCriteria`. `SpotifyTrackSearcher` then builds Spotify query syntax.

| Intent | Search |
|---|---|
| Required artist | Mandatory artist search; absence can fail composition |
| Preferred artist | Mandatory discovery search; absence does not fail generation |
| Required track | `track` search |
| Inspiration track | `track` search, then optional Java expansion for the resolved artist |
| Album | `album` search |
| Genre | One mandatory search per genre, including when artists are also present |
| Language | Keyword discovery using the language name plus mood/concept context |
| International | Broad discovery search; not treated as a verifiable language filter |
| Mood, concept, or occasion and no other discovery keys | Keyword search |
| Year range | `yearFrom` / `yearTo` on the relevant searches |

Keywords are free text. They are not a documented Spotify mood or language filter. They only bias relevance. Java does not claim that a language, genre, mood, or remix search verified those attributes.

Arbitrary planner-generated artist searches are not part of this slice. Optional AI expansion is deferred.

## Search bounds

Defaults, configurable under `app.search`:

| Bound | Default |
|---|---|
| Mandatory searches | 8 |
| Optional / expansion searches | 2 |
| Total Spotify search calls | 10 |
| Unique candidates | 40 |

If the filtered candidate pool is still smaller than the requested track count, Java may run bounded expansion searches. Expansion never relaxes year, exclusion, or required-artist constraints.

## Candidate handling

1. Collect hits from each search.
2. Deduplicate by track URI.
3. Apply Java hard filters:
   - known release year outside the requested range
   - `explicit=true` when clean tracks were required
   - duration above `maxTrackDurationMinutes`
   - excluded artists and tracks
   - inspiration-only tracks
   - excluded version words in the track or album name
4. Ask the AI candidate selector to choose from the remaining trusted candidates.
5. If AI selection fails, use round-robin with an optional per-artist cap.
6. Insert missing required tracks from the filtered candidate pool when possible.
7. Enforce the per-artist cap again.
8. Refuse the request if an exact count, minimum count, required track, or required-artist minimum is still unmet.
9. Apply sequencing: avoid consecutive same artist, then move `startWith` / `endWith` matches.
10. Fit duration without dropping below an exact or minimum count.

Hard constraints are not silently relaxed. If the user asked for exactly 25 tracks and only 12 valid candidates remain, generation fails with a limitation message.

## Year filtering

Search still sends `year:` to Spotify. After mapping, tracks with a known out-of-range year are dropped. Tracks with no release year are kept because the year cannot be disproved. Generation no longer keeps known out-of-range hits just because the in-range subset was empty.

## Genre and popularity limits

Genre search is a hint. Personal track and artist objects do not include genre arrays, so Java cannot verify that a returned track is "alternative rock".

Track popularity is unavailable. `tag:hipster` is an album search tag, not a substitute for track popularity. Popularity remains a soft preference for ranking language, not a hard filter.

## Insufficient results

Java completes the mandatory search plan first. If the candidate pool is still too small, bounded expansion runs. After that:

- non-exact requests may proceed with fewer tracks
- exact or minimum counts fail closed
- required tracks or required-artist minima fail closed

The application does not invent similar artists. Related-artists is unavailable.

Search coverage, candidate coverage, and constraint satisfaction stay separate. Executing an Italian discovery search proves the attempt. It does not prove that every returned track is Italian.

## Sequencing and playlist writes

Generation always uses the Java create path. That path can reorder the selected list before `POST /playlists/{id}/items`. Playlist reorder (`PUT /playlists/{id}/items`) exists on the API but is still stubbed in this app.

Energy-based ordering cannot be measured. If the user asked for a gradual energy increase, the intent is preserved and listed as unsupported for execution.

## Representative multi-search

Request:

> Create a playlist with 90s alternative rock, inspired by Radiohead and The Smashing Pumpkins, with less mainstream songs.

Mandatory searches:

1. Radiohead + 1990-1999
2. The Smashing Pumpkins + 1990-1999
3. alternative rock + 1990-1999

Preferred artists are searched and are not required in the final playlist. Popularity stays a soft preference. Java then filters year and exclusions, selects, and creates the playlist.

Request:

> Create a nostalgic playlist with Italian and international music from the 2000s, avoiding remixes.

Mandatory searches include Italian discovery, English/language discovery when those languages were extracted, and a broad international discovery search, all with `2000–2009`. No artist becomes mandatory unless the intent named one. Remix exclusion remains a title/album heuristic.
