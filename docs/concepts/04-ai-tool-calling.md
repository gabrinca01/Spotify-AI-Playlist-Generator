# 04 — AI tool calling (allow-list, dispatcher, bounds)

**Prerequisites:** [00-GLOSSARY.md](00-GLOSSARY.md), [02-three-ai-ports.md](02-three-ai-ports.md).

---

## What “tool calling” means (without jargon)

Normally an LLM only returns text.

With **tool calling** (also called function calling), the model can return a structured request like:

> “Please run tool `search_spotify_tracks` with artist=Queen, yearFrom=1980, yearTo=1989.”

Your application:

1. receives that request  
2. decides if the tool name is allowed  
3. validates arguments  
4. runs **your** Java code  
5. returns the result to the model  
6. the model may request another tool  

The LLM never opens a TCP connection to Spotify. **You** do.

---

## What we chose

### Allow-listed tools only

| Tool name | Class | Effect |
|-----------|-------|--------|
| `search_spotify_tracks` | `SearchSpotifyTracksTool` | Read catalog |
| `create_spotify_playlist` | `CreateSpotifyPlaylistTool` | Create empty playlist |
| `add_tracks_to_playlist` | `AddTracksToPlaylistTool` | Append tracks |

Unknown tool names → rejected by `AiToolDispatcher`.

### AiTool interface

Each tool implements something like:

- `name()`  
- `execute(request, AiToolExecutionContext)`  

Tools live in the **application** layer and call **ports** (`SpotifyClientPort`), not raw HTTP.

### AiToolDispatcher

Central gate:

- look up tool by name  
- validate  
- execute  
- record metrics / logs (tool name, duration, correlation id — not tokens)

### Bounded loop

Configured roughly as:

- `app.ai.max-tool-iterations` (e.g. 6)  
- `app.ai.tool-timeout-seconds` (e.g. 45)  

This is **not** an unrestricted agent that can loop forever.

Planner adapter: `SpringAiPlannerAdapter` implementing `AiPlannerPort`.

---

## LLM chooses WHAT; Java chooses WHETHER; adapter chooses HOW

| Layer | Responsibility |
|-------|----------------|
| LLM | Which tool next, with which semantic args |
| Application (dispatcher + tools) | Allowed? Valid? Authenticated? Within session rules? |
| Infrastructure (Spotify adapter) | Build query string, HTTP, parse JSON, retries |

This is the project’s AI security slogan. Memorize it.

---

## What we rejected

### Unbounded autonomous agents

“Keep going until the model says stop” with no iteration/timeout caps.

**Why:** Cost, latency, runaway tool calls, harder tests.

### Letting the model call arbitrary HTTP

**Why:** Endpoint sprawl, auth bypass, ToS risk. See [05-no-raw-spotify-urls.md](05-no-raw-spotify-urls.md).

### Implementing tools inside infrastructure with Spotify HTTP duplicated

Tools stay application-facing; one Spotify port implementation does HTTP.

---

## Errors you should be able to explain

| Situation | Behavior (conceptually) |
|-----------|-------------------------|
| Unknown tool | Reject |
| Bad args (empty criteria, URLs) | Validation error |
| Empty search | Structured empty list, not necessarily a crash |
| Max iterations | Stop planning; fallback path may still create from candidates |
| Create without add | Validation failure — do not silently fill |
| Circuit breaker open on AI | Deterministic search via intent mapper + same search tool |

---

## Interview answer

> “Tool calling means the model requests named capabilities. Our dispatcher allow-lists three tools. Arguments are untrusted. Tokens and user id come from AiToolExecutionContext, never from the model. The loop is capped by iterations and timeout.”

---

## Where to look

- `application/tool/AiTool.java`
- `application/tool/AiToolDispatcher.java`
- `application/tool/*Tool.java`
- `infrastructure/adapter/ai/SpringAiPlannerAdapter.java`
- `docs/ARCHITECTURE.md` → “AI Tool Calling Architecture”
- Tests: `AiToolDispatcherTest`, `*ToolTest`, orchestration tests
