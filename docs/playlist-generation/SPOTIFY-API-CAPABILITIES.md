# Spotify Web API capabilities for playlist generation

**Reviewed:** 21 December 2026  
**Primary sources:**

- Personal OpenAPI spec: https://developer.spotify.com/reference/web-api/open-api-schema-personal.yaml
- Web API overview: https://developer.spotify.com/documentation/web-api
- Access tiers: https://developer.spotify.com/personal/documentation/web-api/concepts/access-tiers
- Scopes: https://developer.spotify.com/personal/documentation/web-api/concepts/scopes
- Search tutorial: https://developer.spotify.com/personal/documentation/web-api/tutorials/search-catalog
- February 2026 changelog: https://developer.spotify.com/personal/documentation/web-api/references/changes/february-2026
- March 2026 changelog: https://developer.spotify.com/personal/documentation/web-api/references/changes/march-2026
- December 2026 changelog: https://developer.spotify.com/personal/documentation/web-api/references/changes/december-2026
- Audio Features reference (Deprecated, Restricted): https://developer.spotify.com/documentation/web-api/reference/get-audio-features
- Recommendations reference (Deprecated): https://developer.spotify.com/documentation/web-api/reference/get-recommendations

This document records what the current Personal-tier Web API actually exposes. It does not invent endpoints from older tutorials. Classification labels:

| Label | Meaning |
|---|---|
| Available and usable | Present on the Personal OpenAPI path list and usable with the app's current or requestable scopes. |
| Available with restrictions | Present, but limited by tier, scope, quota, result size, or incomplete metadata. |
| Deprecated | Official reference marks the endpoint deprecated or restricted. |
| Unavailable | Not present on the Personal OpenAPI path list reviewed on this date. |
| Requires further verification | Public docs conflict or a live call would be needed to confirm runtime behavior. |

The application currently authenticates users and calls catalog search plus playlist write endpoints. It does not call recommendations, audio features, related artists, or listening-history endpoints.

---

## 1. Access tier and auth assumptions

| Item | Status | Notes |
|---|---|---|
| Personal tier | Available with restrictions | Owner plus up to five allowlisted users. App owner needs Premium. Non-commercial. |
| Business tier | Available with restrictions | Registered business, KYB, approval. Broader audience. |
| User access token | Available and usable | Search and playlist writes in this app use the signed-in user's token. |
| Client credentials | Available and usable | Public catalog only. This app does not use it. |
| `market` query parameter | Available with restrictions | Search tutorial: with a user token, the account country takes priority over `market`. Personal profiles do not include country (`user-read-private` is not returned for Personal apps). |

Current scopes in `application.yml`: `playlist-modify-private`, `playlist-modify-public`, `playlist-read-private`, `user-read-email`, `user-read-private`. Search itself needs a token but no extra catalog scope.

---

## 2. Track search

**Endpoint:** `GET /search`  
**Status:** Available with restrictions  
**OpenAPI policy label:** `MachineLearning`

### Query parameters

| Parameter | Status | Limitation |
|---|---|---|
| `q` | Available and usable | Required. Max length 250. Free text plus field filters. |
| `type` | Available and usable | Required. `album`, `artist`, `playlist`, `track`, `show`, `episode`, `audiobook`. Comma-separated types allowed. |
| `limit` | Available with restrictions | Default 5. Maximum 10 per requested type. February 2026 reduced the old maximum of 50. |
| `offset` | Available with restrictions | `offset + limit` cannot exceed 1000. |
| `market` | Available with restrictions | ISO 3166-1 alpha-2. User-token country can override it. |
| `best_match` | Available and usable | Added December 2026. Default `false`. When `true`, at most one best match is returned beside the regular results. |
| `include_external` | Available and usable | `audio` marks externally hosted audio as playable. Not used by this app. |

### Field filters documented on `q`

| Filter | Applies to | Use for playlist intent |
|---|---|---|
| `track` | tracks | Required or inspiration track titles. |
| `artist` | albums, artists, tracks | Named artists. Soft matching; this app already re-checks artist credits. |
| `album` | albums, tracks | Album-inspired requests. |
| `year` | albums, artists, tracks | Single year or range, e.g. `1955-1960`. |
| `genre` | artists, tracks | Genre and some subgenre strings. Not a guaranteed taxonomy. |
| `isrc` | tracks | Exact recording lookup if the user supplied an ISRC. Rare. |
| `upc` | albums | Album identifier. Rare. |
| `tag:new` | albums | Albums released in the past two weeks. |
| `tag:hipster` | albums | Albums in the lowest 10% popularity. Album-only. Not a track popularity score. |

Search does **not** document filters for mood, energy, danceability, language, explicitness, remix/live, or mainstream versus underground tracks.

### Track metadata returned by search

From the Personal `TrackObject` / `TrackBase` schema, a search hit can include:

- `id`, `uri`, `name`
- `duration_ms`
- `explicit`
- `artists[]` with `id` and `name`
- `album` with name and `release_date`
- `available_markets` (restored on Personal in December 2026; schema still marks the field deprecated)
- `external_ids` (restored March 2026; schema still marks deprecated)

**Not present** on the Personal artist or track schemas reviewed here:

- track `popularity`
- artist `popularity`
- album `popularity`
- artist `genres`
- artist `followers`

February 2026 removed those popularity and follower fields. The December 2026 Personal restoration list does **not** include popularity or artist genres.

### Search limitations that affect intent

- One query is rarely enough for multi-artist or multi-genre requests.
- `limit` 10 means a 25-track playlist needs pagination or several searches.
- Genre search is relevance-based. Java must still treat genre as a search hint, not a verified label on each track, because this app does not receive genre arrays on track or artist objects.
- Year filtering can use `year:` in the query and album `release_date` after mapping. Missing release dates cannot be proven to match.
- Search order is not a documented popularity ranking.

---

## 3. Artist information

| Capability | Endpoint | Status | Notes |
|---|---|---|---|
| Search artists | `GET /search?type=artist` | Available and usable | Current app resolves an artist name this way. |
| Get artist | `GET /artists/{id}` | Available and usable | Personal schema returns id, name, images, URIs. No genres, followers, or popularity. |
| Get several artists | `GET /artists?ids=` | Available and usable | Restored on Personal in December 2026. Max 50 IDs. |
| Artist albums | `GET /artists/{id}/albums` | Available with restrictions | `limit` max 10. Useful for discography searches. |
| Artist top tracks | `GET /artists/{id}/top-tracks` | Unavailable | Removed February 2026. Not on the Personal path list. |
| Related artists | `GET /artists/{id}/related-artists` | Unavailable | Removed for new apps in November 2024. Not on the Personal path list. |
| Artist genres | artist object field | Unavailable | Not on the Personal `ArtistObject` schema. Do not plan genre verification from artist lookup. |

"Similar artists" cannot be resolved through a related-artists endpoint. The planner can only search the named artist, search a user-supplied similar artist, or use genre/year text. It must not invent similar artists and treat them as Spotify facts.

---

## 4. Album and track information

| Capability | Endpoint | Status | Notes |
|---|---|---|---|
| Get track | `GET /tracks/{id}` | Available and usable | Same core metadata as search hits. |
| Get several tracks | `GET /tracks?ids=` | Available and usable | Restored on Personal in December 2026. Max 50? Spec says maximum 100 IDs. |
| Get album | `GET /albums/{id}` | Available and usable | |
| Get several albums | `GET /albums?ids=` | Available and usable | Restored December 2026. |
| Album tracks | `GET /albums/{id}/tracks` | Available and usable | Useful when the user names an album. |
| Duration | track `duration_ms` | Available and usable | Can enforce "no song longer than six minutes" and target playlist duration. |
| Release date | album `release_date` | Available and usable | Precision may be year, month, or day. |
| Explicit flag | track `explicit` | Available and usable | `false` means no explicit lyrics **or unknown**. |
| Popularity | track/album/artist `popularity` | Unavailable | Removed February 2026 and not restored in the December 2026 Personal field list. |
| Track-album relationship | track.album | Available and usable | Album name and release date are present on search hits. |

Live, remix, acoustic, cover, and karaoke are **not** dedicated fields. They can only be approximated by words in the track or album name. That heuristic is imperfect and must not be treated as a guaranteed classifier.

Language is not a track search field. A language preference can influence query text, but Spotify does not return a reliable language label on the track objects this app maps.

---

## 5. Playlist functionality

| Operation | Endpoint | Status | Scope | Current app |
|---|---|---|---|---|
| Create playlist | `POST /me/playlists` | Available and usable | `playlist-modify-public` and/or `playlist-modify-private` | Used. Creates private playlists. |
| Change details | `PUT /playlists/{id}` | Available and usable | playlist modify | Path constant exists. Not used by generation. |
| Add items | `POST /playlists/{id}/items` | Available and usable | playlist modify | Used. Max 100 URIs per request. Optional `position` inserts instead of appending. |
| Reorder or replace | `PUT /playlists/{id}/items` | Available and usable | playlist modify | Implemented as a stub. Reorder uses `range_start`, `insert_before`, `range_length`, `snapshot_id`. |
| Remove items | `DELETE /playlists/{id}/items` | Available and usable | playlist modify | Stub only. |
| Get playlist | `GET /playlists/{id}` | Available and usable | token; private reads need `playlist-read-private` | Used to confirm access. |
| Get items | `GET /playlists/{id}/items` | Available with restrictions | `playlist-read-private` | Stub. Spotify-owned editorial playlists return 404. |
| List current user playlists | `GET /me/playlists` | Available and usable | `playlist-read-private` | Used by list flow, not generation. |
| Deprecated track routes | `/playlists/{id}/tracks` | Deprecated | | Do not use. Replaced by `/items` in February 2026. |

Playlist description can be set at creation. Sequencing can be achieved by:

1. Adding tracks in the desired order, including `position` if inserting.
2. Reordering after the fact with `PUT /playlists/{id}/items`.

The current generator appends tracks. It does not reorder. Energy-based sequencing cannot be measured from current metadata.

"Create something similar to this playlist" is only directly supported if the app can read that playlist's items. Editorial Spotify playlists are not readable. User-owned accessible playlists can be read, subject to visibility and scopes. The user usually will not provide a Spotify ID.

---

## 6. Audio characteristics and recommendations

| Capability | Endpoint | Status | Notes |
|---|---|---|---|
| Audio features | `GET /audio-features/{id}` | Deprecated | Reference page: Deprecated, Restricted. Policy note on the same page prohibits ingesting Spotify Content into ML/AI. |
| Several audio features | `GET /audio-features?ids=` | Deprecated | Same family. |
| Audio analysis | `GET /audio-analysis/{id}` | Deprecated | November 2024 restriction for new apps. |
| Danceability, energy, valence, acousticness, instrumentalness, tempo, speechiness | audio-features fields | Unavailable for this app | Do not build intent execution around these values. |
| Recommendations | `GET /recommendations` | Deprecated | Reference page marked Deprecated. Seeds and `min_*` / `max_*` audio filters are not a current Personal capability. |
| Available genre seeds | `GET /recommendations/available-genre-seeds` | Unavailable | Not on the Personal path list. |
| Popularity filtering | recommendations `min_popularity` or track popularity | Unavailable | Popularity field removed. |

Mood and energy remain valid **user intent**. They can influence search wording and later selection heuristics based on title/album text only. They cannot be executed as Spotify audio-feature filters.

Instrumental preference has the same limit: there is no instrumentalness field available to this app. Title heuristics such as "instrumental" are incomplete.

---

## 7. User listening data

| Capability | Endpoint | Status | Scope | Current generation use |
|---|---|---|---|---|
| Top items | `GET /me/top/{type}` | Available with restrictions | `user-top-read` | Not requested. Not used. |
| Recently played | `GET /me/player/recently-played` | Available with restrictions | `user-read-recently-played` | Not requested. Not used. |
| Saved tracks | `GET /me/tracks` | Available with restrictions | `user-library-read` | Not used. |

These endpoints are outside this milestone. "Something like my favorite band" cannot be answered from Spotify listening history unless those scopes and a later product decision are added. The generator should ask for clarification instead of guessing.

---

## 8. What intent dimensions can actually be executed

| User dimension | Can Spotify execute it directly? | Practical strategy |
|---|---|---|
| Artist name | Yes, with soft search | `artist:` search plus credit check. |
| Genre / subgenre | Partially | `genre:` search. Cannot verify genre on returned tracks. |
| Year / decade | Yes, with caveats | `year:` plus album release year. |
| Track title | Yes | `track:` search. |
| Album title | Yes | `album:` search, or album lookup then album tracks. |
| Track count | Application-side | Search enough candidates, then select. |
| Duration | Application-side | Sum `duration_ms`. |
| Max track length | Application-side | Filter `duration_ms`. |
| Explicit exclusion | Mostly | Filter `explicit=true`. Unknown clean status remains possible. |
| Exclude artist / track | Application-side | Filter mapped names. |
| Max tracks per artist | Application-side | Count primary artist. |
| Avoid consecutive same artist | Application-side | Reorder after selection. |
| Required tracks | Mostly | Search title, then require a match in the candidate pool. |
| Mood / energy | No direct API | Keep as semantic intent. Search with user words and genre/artist constraints. Do not claim audio-feature matching. |
| Similar artists | No related-artists API | Search only artists the user named, or ask. |
| Mainstream / hidden gems | No popularity field | Soft preference only. `tag:hipster` is album search only and is not a precise substitute. |
| Language | No reliable field | Soft query hint only. |
| Live / remix / acoustic | No dedicated field | Optional name heuristic; report limitation if it is a hard constraint that cannot be verified. |
| Playlist reference | Restricted | Only if a readable playlist ID or URL is supplied and scopes allow it. |
| Soundtrack / movie | No dedicated API | Interpret as text search terms the user supplied. Do not invent a soundtrack listing. |

---

## 9. Implications for the intent model

1. Keep `PlaylistIntent` independent of Spotify query syntax. A translator builds `TrackSearchCriteria`.
2. Represent mood, energy, discovery, language, and version preferences even when Spotify cannot measure them.
3. Mark unsupported hard constraints instead of silently dropping them.
4. Use multiple searches because `limit` is 10 and genre/artist filters are incomplete.
5. Enforce duration, explicit flags, exclusions, and per-artist caps in Java from mapped metadata.
6. Do not add recommendations, audio features, related artists, top tracks, or popularity scores to the generation path.
7. Do not treat model-generated Spotify IDs as trusted identifiers. Resolve names through search.

The current integration already uses `GET /search`, artist resolution, `POST /me/playlists`, and `POST /playlists/{id}/items`. The unused but available capabilities most relevant to richer intent are track `explicit`, duration filtering, album search, pagination, and ordered adds.
