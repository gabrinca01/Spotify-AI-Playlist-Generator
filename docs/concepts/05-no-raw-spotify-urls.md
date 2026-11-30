# 05 — Why the LLM never builds Spotify URLs

**Prerequisites:** [04-ai-tool-calling.md](04-ai-tool-calling.md), [00-GLOSSARY.md](00-GLOSSARY.md).

---

## What a Spotify search URL is

Spotify’s Web API search looks roughly like:

```text
GET https://api.spotify.com/v1/search?q=artist:Queen%20year:1980-1989&type=track&limit=10
```

That string encodes:

- host and path (`/v1/search`)  
- query language (`artist:`, `year:`)  
- pagination / limit  
- (implicitly) which API version you use  

Building this correctly is **adapter work**, not “creative AI work.”

---

## What we chose

The model returns **semantic fields**, for example:

```json
{
  "artist": "Queen",
  "yearFrom": 1980,
  "yearTo": 1989,
  "limit": 10
}
```

Java path:

```text
TrackSearchToolRequest (untrusted)
  → TrackSearchCriteria (validated domain)
  → SpotifyTrackSearcher builds the real q= string
  → HTTP via Spotify client
```

Same philosophy for create/add: name, description, track ids — **never** full URLs, HTTP methods, or user ids.

---

## What we rejected

### “Let the model return the URL; we just fetch it”

**Problems:**

1. **Wrong endpoints** — model might invent `/v1/me/top/tracks` or deprecated paths  
2. **Limit bypass** — request `limit=100` when policy says max 10–30 per call  
3. **Skip your logic** — artist-id resolution, field filters, error mapping  
4. **Security smell** — teaching the model that “any Spotify URL is fine” blurs the allow-list  

### Hard-coding query strings inside the use case

Also rejected: use cases shouldn’t know Spotify’s query DSL. That belongs in `SpotifyTrackSearcher` (infrastructure).

---

## Connection to Spotify compliance

ADR-007 / `docs/SPOTIFY_API.md`: use non-deprecated endpoints, respect rate limits, minimum scopes.

If the model built URLs, compliance would depend on prompt luck. If Java builds URLs, compliance is **code-reviewed**.

---

## Interview answer

> “We treat Spotify HTTP as an implementation detail of the adapter. The LLM proposes semantic search criteria. TrackSearchCriteria rejects URLs. SpotifyTrackSearcher constructs the query. That keeps endpoint allow-listing and limits under our control.”

---

## Where to look

- `domain/playlist/TrackSearchCriteria.java` (rejects bad input)
- `infrastructure/adapter/spotify/SpotifyTrackSearcher.java`
- `docs/SPOTIFY_API.md`
- `docs/ARCHITECTURE.md` → “Why the LLM does not construct raw Spotify URLs”
