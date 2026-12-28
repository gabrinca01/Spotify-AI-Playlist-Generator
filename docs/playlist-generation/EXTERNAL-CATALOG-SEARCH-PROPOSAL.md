# Proposal: Search an External Music Catalog, Write Playlists on Spotify

**Status:** Proposal for later discussion. Not an accepted architecture and not an implementation plan.  
**Date:** 22 December 2026  
**Scope:** Playlist discovery and selection. Spotify login and playlist writes stay in place.  
**Related documents:**

- [SPOTIFY-API-CAPABILITIES.md](SPOTIFY-API-CAPABILITIES.md)
- [SEARCH-STRATEGY.md](SEARCH-STRATEGY.md)
- [INTENT-MODEL.md](INTENT-MODEL.md)
- [../spotify/POLICY-COMPLIANCE-ARCHITECTURE-REVIEW.md](../spotify/POLICY-COMPLIANCE-ARCHITECTURE-REVIEW.md)

This document records an architectural option. It is not legal advice, not a Spotify or Discogs approval, and not a claim that any design is compliant.

---

## 1. Why this proposal exists

The current generator uses Spotify for three jobs:

1. User login
2. Catalog search
3. Playlist creation and track addition

Login and playlist writes still belong on Spotify. Catalog search is the weak part.

Manual testing on 22 December 2026 showed a concrete failure. The prompt was:

> Create a nostalgic playlist with Italian and international music from the 2000s, avoiding remixes.

Intent extraction recorded no artist, years `2000–2009`, languages `Italian, English`, and a remix exclusion. The only Spotify search that ran was:

```text
artist=Eros Ramazzotti year=2000-2009 limit=5
```

The playlist contained two Eros Ramazzotti tracks. The extracted intent and the executed search diverged. The planner invented one artist, searched once, and stopped.

Two separate problems produced that result:

| Problem | What happened |
|---|---|
| Orchestration | The AI planner chose the Spotify queries. Java did not force a multi-search from the extracted intent. |
| Catalog limits | Spotify search cannot reliably execute language, mood, remix classification, or genre verification. One search page is small. |

Replacing Spotify search does not by itself fix the first problem. A later design still needs deterministic search planning from `PlaylistIntent`. External catalogs matter because even a well-planned Spotify search cannot verify several fields the user cares about.

---

## 2. Current constraints

### 2.1 Spotify search and metadata

From the Personal Web API review:

- Search filters include `track`, `artist`, `album`, `year`, `genre`, `isrc`, and `upc`.
- Search does not document filters for language, mood, energy, remix/live, or mainstream versus underground.
- Track objects mapped by this app contain id, name, artists, album, duration, explicit flag, and release date.
- Track language is not present.
- Genre on returned tracks cannot be verified from the metadata this app receives.
- Audio features, recommendations, related artists, and top tracks are unavailable or deprecated.
- `GET /search` is labeled `MachineLearning` in Spotify's OpenAPI policy file.

Language, remix, and genre can currently be approximated only by query text or title heuristics. Those heuristics are incomplete.

### 2.2 Spotify content and AI

The 21 December 2026 policy review concluded that sending Spotify search hits into Groq conflicts with the published prohibition on ingesting Spotify Content into a machine learning or AI model. Spotify Content includes catalog metadata obtained through the Spotify Platform.

The current runtime still does that in two places:

- The planner receives `search_spotify_tracks` results.
- Candidate selection ranks Spotify track views.

A later redesign should keep Spotify metadata out of every model call. That requirement remains even if search stays on Spotify.

Developer Policy III.3, the AI-assistant clause, is still unresolved. Moving search off Spotify does not settle that clause.

### 2.3 What must stay on Spotify

A Spotify playlist can contain only Spotify track URIs. Any external catalog therefore ends in a resolution step:

1. Discover and select recordings outside Spotify.
2. Map each selected recording to a Spotify track, preferably by ISRC.
3. Create the playlist with the signed-in user's Spotify token.

Spotify remains necessary for identity resolution, market availability, and writes.

---

## 3. Proposed direction

Split the pipeline into four stages:

```text
User prompt
    → intent extraction from user text
    → discovery search on an external catalog
    → deterministic filtering and selection
    → Spotify ISRC / identity resolution
    → Spotify playlist write
```

| Stage | Owner | Model sees |
|---|---|---|
| Intent extraction | Groq, from the user's prompt | User-authored text and the intent schema |
| Discovery search | Java, against Discogs and MusicBrainz | Nothing from Spotify |
| Selection | Java heuristics first; optional later ranking of non-Spotify candidates | External catalog metadata only, if terms allow |
| Resolution and write | Java, Spotify adapter | Nothing is sent back to the model |

The AI planner should stop calling Spotify search, create, and add tools. Those operations become application-owned.

This is an evolution of Option A from the policy review: LLM for intent, Java for search, selection, and Spotify writes. The change in this proposal is the catalog used for discovery.

---

## 4. Catalog roles

No single public source covers genre, mood, year, language, version, and Spotify identity. The proposal uses each source for one job.

### 4.1 Discogs: discovery

Discogs search is closer to the extracted intent than either Spotify or MusicBrainz recording search.

Documented search parameters include:

- `q`, `type`, `title`, `release_title`, `artist`, `track`
- `genre`, `style`
- `year`, `country`, `format`
- `label`, `catno`, `barcode`

That is useful for requests such as “90s alternative rock” or “Italian releases from 2003”.

Limits:

- Search is release-oriented. A playlist still needs track-level selection.
- Search has no language parameter.
- Results are capped at the first 10,000 matches; queries must be narrowed.
- Authentication is required.
- Catalog data used under CC0 is distinct from restricted Discogs data. API terms still apply, including cache limits.
- Discogs IDs are not Spotify IDs.

Discogs is the proposed first discovery source, not the final identity source.

### 4.2 MusicBrainz: identity, language, version, ISRC

MusicBrainz is the proposed matching and verification catalog.

Useful search surfaces:

| Index | Useful fields |
|---|---|
| Recording | title, artist, date, first release date, duration, ISRC, country, release type, comment, tag |
| Release | title, artist, date, country, `lang`, script, type, status |
| Work | title, related artist, lyric language `lang`, linked recording |
| Artist | name, alias, country, area, type, tag |

Important limits:

- Recording search has no language field. Language lives on works and releases, and coverage is incomplete.
- Release `lang` often describes the release, not a guaranteed lyric language for every track.
- Tags are community labels.
- Mood, energy, and popularity are not first-class search fields.
- Rate limit is about one request per second. Non-commercial API use is free; commercial use needs a MetaBrainz plan.
- Core data is CC0. Tags and ratings have a different license.

MusicBrainz is the right place to answer “which recording is this, what year, what ISRC, is this a live or remix take, what language is the work?” It is a weaker place to answer “find 25 songs that feel like this request.”

### 4.3 Spotify: resolution and writes

After selection, Java resolves each recording to a Spotify track:

1. Prefer `GET /search?q=isrc:{ISRC}`.
2. If ISRC is missing, use a conservative title + artist + duration match.
3. Drop unresolved or unavailable tracks and report them.
4. Create the playlist and add the resolved Spotify URIs.

Spotify lookup results stay inside the Spotify adapter and the playlist write path. They are not added to prompts, tool results for the model, embeddings, preference memories, or eval fixtures.

### 4.4 Optional later sources

| Source | Possible use | Why it is not the first choice |
|---|---|---|
| Last.fm | Mood tags, similar artists | API terms restrict commercial use and harvesting / AI training |
| ListenBrainz | Similar recordings by MusicBrainz ID | Useful after a seed recording exists; not an intent search catalog |
| Wikidata | Language, genre, ISRC, sometimes Spotify ID | Coverage is too sparse for ordinary playlist generation |
| Deezer | Track search with ISRC, duration, BPM | Terms prohibit using Content with AI systems or LLMs; developer portal and unauthenticated API access are scheduled to close in January 2027 |
| Apple Music | Catalog search and ISRC lookup | Search is still mostly a text term; API use is tied to Apple Music, not Spotify playlist writing |

Mood remains the hardest field. None of the first-choice catalogs provides a reliable energy or mood score.

---

## 5. Example flow

Request:

> Create a nostalgic playlist with Italian and international music from the 2000s, avoiding remixes.

Proposed execution:

1. Extract intent: years 2000–2009, languages Italian and English, exclude remixes, nostalgic mood, default track count.
2. Discogs discovery, several narrowed searches, for example Italian releases in 2000–2009 and international releases in the same range.
3. Expand selected releases to tracks.
4. MusicBrainz match by artist, title, year, and ISRC. Drop remix/live comments and secondary types where present. Use work language when available.
5. Select a diverse set in Java: year in range, version allowed, artist spread, language where known.
6. Resolve ISRCs on Spotify.
7. Write the playlist.

The console should still show:

- extracted intent
- external searches actually performed
- selected catalog recordings
- Spotify matches and unresolved items
- final playlist tracks

That preserves the current testing goal: inspect what was understood, what was searched, and what was written.

---

## 6. Hexagonal impact

The change fits the existing port/adapter layout if discovery is a new outbound port.

Possible ports:

- `CatalogDiscoveryPort` — Discogs search
- `RecordingIdentityPort` — MusicBrainz match, language, ISRC
- existing `SpotifyClientPort` — ISRC resolution, playlist create, add tracks

Application orchestration would own search planning from `PlaylistIntent`. The domain would keep `PlaylistIntent` as the user request. Catalog-specific query syntax would stay in adapters.

Preference memory stays isolated. Confirmed user text may later influence intent or selection. Spotify or Discogs payloads should not be copied into memories or embeddings.

---

## 7. What this proposal does not solve

- Planner behavior. Search must be planned from intent in Java. An external catalog still fails if the orchestrator invents one artist and stops.
- Perfect language detection. MusicBrainz language coverage is incomplete.
- Mood and energy. These remain soft preferences unless a permitted source is added later.
- Catalog mismatch. A Discogs or MusicBrainz recording may be a remaster, a regional edition, or unavailable on Spotify.
- Matching errors. ISRC is the clean path. Title matching needs conservative rules and a visible failure state.
- Spotify Policy III.3. Creating Spotify playlists from an AI-interpreted request may still need Spotify clarification.
- Licensing. Discogs, MusicBrainz, and any later source must be re-checked before implementation, including AI use, caching, attribution, and commercial use.

---

## 8. Alternatives considered

| Option | Summary | Assessment |
|---|---|---|
| Keep Spotify search, fix the planner | Java issues several Spotify searches from intent | Smallest change. Improves the Eros Ramazzotti failure. Language and genre remain unverifiable. Spotify hits still must stay out of the model. |
| MusicBrainz only | Search works and recordings, then resolve to Spotify | Strong identity and ISRC path. Weaker discovery for genre/style playlist requests. |
| Discogs only | Search releases by genre/style/year | Better discovery. Weak recording identity and language. |
| Deezer or Apple Music as discovery | Streaming-catalog search, then map to Spotify | Search is still catalog-text oriented. Terms and product fit are worse for this app. |
| Discogs + MusicBrainz + Spotify | Discover, identify, write | Proposed direction. More moving parts, better match to intent fields. |

The smallest useful experiment, if this proposal is accepted later, is not a full rewrite. It is a discovery spike:

1. Take 10 real prompts from the testing console.
2. Run Discogs + MusicBrainz searches by hand or with a throwaway script.
3. Measure ISRC hit rate on Spotify.
4. Compare candidate quality with the current Spotify-search playlists.

That spike should happen before any production adapter work.

---

## 9. Open questions

1. Is Discogs + MusicBrainz acceptable for a personal, non-commercial testing app under each service's current terms?
2. May non-Spotify catalog metadata be sent to Groq for ranking, or should selection stay fully deterministic?
3. What unresolved-match rate is acceptable before playlist creation fails closed?
4. Should language remain “best effort” when MusicBrainz has no work language?
5. Should Last.fm or ListenBrainz be deferred until the identity path works?
6. Does Spotify Policy III.3 allow this assistant at all, even with deterministic writes?
7. Should the testing console gain a catalog-debug view before the backend switch?

---

## 10. Suggested decision rule

Adopt this proposal only if a spike shows all of the following:

- Intent-driven Discogs/MusicBrainz searches produce a broader candidate pool than the current single Spotify search.
- Most selected recordings resolve to Spotify by ISRC or a strict fallback.
- Unresolved tracks can be shown clearly in the testing console.
- No Spotify metadata is required in model prompts.
- Terms of use for the chosen catalogs allow the intended personal use.

If the spike fails on match rate or catalog coverage, keep Spotify as the write target and first fix deterministic Spotify search planning. That smaller change still addresses the planner failure observed on 22 December 2026.
