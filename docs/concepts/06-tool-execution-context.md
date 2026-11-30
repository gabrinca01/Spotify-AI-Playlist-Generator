# 06 — AiToolExecutionContext (session memory for one generate request)

**Prerequisites:** [04-ai-tool-calling.md](04-ai-tool-calling.md), [12-oauth-and-security-boundary.md](12-oauth-and-security-boundary.md) (can read after).

---

## Plain English problem

During one “generate playlist” request, several tool calls happen over time:

1. search → returns tracks A, B, C  
2. search again → D, E  
3. create playlist → playlist id `pl_123`  
4. add tracks → should only add from A–E, and only to `pl_123`  

The LLM is **stateless** between tool calls except for chat history (unreliable and unsafe for security). You need **authoritative session state** owned by Java.

---

## What is AiToolExecutionContext?

A **request-scoped** object created once per `planPlaylist` (or equivalent) call. Passed into every tool execution.

It typically carries:

| Field idea | Why |
|------------|-----|
| Authenticated `UserId` | Owner of the playlist — **not** from LLM args |
| `OAuthToken` | Spotify credentials — **not** from LLM args |
| Collected candidate tracks / ids | Trust set for add / selection |
| Playlist id created in this session | Add target must match |
| Tracks already added in this request | In-request idempotency / duplicate skip |
| Correlation id | Logging across steps |

File: `application/tool/AiToolExecutionContext.java`

---

## Candidate trust boundary (critical)

**Rule:** The LLM may only add track ids that appear in the candidate set collected from **this session’s searches**.

Example:

- Candidates: `A, B, C, D`  
- Model asks to add `A, C, X, C`  
- Java accepts `A, C` — drops `X`, dedupes `C`

Syntactically valid Spotify ids that were **never searched** are still rejected. Otherwise the model could “hallucinate” hits and write arbitrary catalog into the user’s playlist.

The same idea appears in `CandidateSelectionValidator` for the non-tool selection path ([08](08-java-validation-authority.md)).

---

## Playlist id lifecycle

1. `create_spotify_playlist` succeeds → store id on context  
2. `add_tracks_to_playlist` receives an id from the model  
3. Java checks: equals session id?  
4. Then confirms access via `SpotifyClientPort.getPlaylist` with the real token  

**Rejected alternatives:**

- Trusting whatever playlist id the model invents (could be another playlist)  
- Global static “currentPlaylistId” (breaks under concurrent users)  
- Relying only on chat text (“remember we created pl_123”)

---

## What we rejected

| Idea | Why not |
|------|---------|
| Put access token on Spring `Principal` | Larger leak surface if principal is logged/serialized |
| Let tool args include `userId` / `accessToken` | Trivial privilege escalation |
| Process-wide mutable session map | Race conditions between requests |

---

## Interview answer

> “AiToolExecutionContext is per-request session state. We inject the authenticated user and OAuth token from the use case. Tools accumulate search candidates and the created playlist id. Add-track validates against that set so the model cannot invent tracks or target foreign playlists.”

---

## Where to look

- `application/tool/AiToolExecutionContext.java`
- `application/tool/AddTracksToPlaylistTool.java`
- `application/tool/CreateSpotifyPlaylistTool.java`
- `docs/ARCHITECTURE.md` → “Candidate track trust boundary” / “Playlist ID lifecycle”
