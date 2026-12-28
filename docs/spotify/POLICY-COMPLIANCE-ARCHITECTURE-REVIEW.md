# Milestone 7 — Spotify Integration: Policy Compliance & Architecture Review

**Review date:** 21 December 2026  
**Scope:** Investigation and architecture design only. No application source, prompts, dependencies, migrations, or preference-memory behavior were changed.  
**Status of this document:** Engineering review of public Spotify developer materials and this repository. It is not legal advice, not a Spotify approval, and not a claim of compliance.

This review distinguishes four kinds of statements:

| Label | Meaning |
|---|---|
| **Explicit requirement** | Wording found in a current official Spotify source. |
| **Reasonable interpretation** | A reading of that wording that is plausible, but not confirmed by Spotify. |
| **Conservative engineering decision** | A design choice we should make even if a narrower reading might later prove possible. |
| **Unresolved** | A question the public documents do not answer with enough certainty. |

---

## 1. Executive summary

The current playlist-generation workflow is a text-based AI playlist assistant. A user writes a natural-language request. Groq extracts structured intent. Spring AI then lets the model call `search_spotify_tracks`, `create_spotify_playlist`, and `add_tracks_to_playlist`. Search results returned to the model include Spotify track URI, name, artist, album, duration, and release year. If the planner does not finish create-and-add, a second Groq call ranks those same Spotify fields and returns selected IDs.

That design conflicts with current official restrictions on ingesting Spotify Content into a machine learning or AI model. Spotify Content is defined broadly as any content, data, information, or material made available through or obtained by using the Spotify Platform or Spotify Service. Track names, artist names, album names, IDs, URIs, durations, search results, and playlist metadata obtained from the API fall inside that definition. Temporary processing is not written as an exemption.

A separate and unresolved issue remains even if Spotify metadata is later kept out of model prompts: Developer Policy III.3 says, without a terminating period in the fetched page, “Do not create an agent or assistant (including any AI agent or AI assistant) or any SDA that enables a user to control Spotify with their voice, eyes, haptics, or any other gesture or biological output”. One grammatical reading covers any AI agent or AI assistant. Another reading ties the prohibition to voice, gaze, haptics, gesture, or biological control. Removing Spotify metadata from prompts does not settle that clause.

The user-preference subsystem is currently isolated from Spotify catalog data. Memories are user-authored text, confirmation is required before permanent use, embeddings are generated only from confirmed memory content or a user-typed retrieval query, and the retrieval eval datasets state that they contain no Spotify catalogue data. Playlist generation does not currently call preference retrieval. That isolation should be preserved. Preference work can continue independently of Spotify, provided Spotify-derived metadata is never copied into memories, embeddings, retrieval documents, or eval fixtures.

**Recommended architecture, pending Spotify clarification:** Option A — LLM intent extraction over user-authored text and authorized preference context, followed by deterministic Java search, filtering, selection, playlist creation, and track addition. Option B still looks like an AI agent that operates Spotify and cannot meaningfully rank without seeing results. Option C is the fallback if Spotify treats any AI playlist assistant as prohibited.

No architecture in this document is declared compliant. Implementation must wait for an explicit product decision after this review, and the blocking Policy III.3 question should be sent to Spotify before the Spotify-facing redesign is built.

---

## 2. Official policy sources and relevant provisions

All sources below were retrieved from official Spotify developer sites on **21 December 2026**. Quotations are taken from those pages. Where a page shows a date, that date is recorded. Public pages can change; this review reflects the text available on the review date.

### 2.1 Source register

| Source | URL | Date shown on page | Reviewed |
|---|---|---|---|
| Spotify Developer Terms | https://developer.spotify.com/terms | Last Updated: December 8, 2026 | 21 December 2026 |
| Spotify Developer Policy | https://developer.spotify.com/policy | Effective as of 7 January, 2027 | 21 December 2026 |
| Updates to Spotify for Developers | https://developer.spotify.com/blog/2026-12-08-updates-to-spotify-for-developers | December 8, 2026 | 21 December 2026 |
| Web API overview | https://developer.spotify.com/documentation/web-api | No revision date on the fetched page | 21 December 2026 |
| Personal Web API overview | https://developer.spotify.com/personal/documentation/web-api | No revision date on the fetched page | 21 December 2026 |
| Access tiers | https://developer.spotify.com/personal/documentation/web-api/concepts/access-tiers | No revision date on the fetched page | 21 December 2026 |
| Build with Agents (Personal) | https://developer.spotify.com/personal/documentation/web-api/tutorials/building-with-ai | No revision date on the fetched page | 21 December 2026 |
| Personal OpenAPI spec | https://developer.spotify.com/reference/web-api/open-api-schema-personal.yaml | Spec `info.version`: 1.0.0 | 21 December 2026 |
| OpenAPI policy labels | https://developer.spotify.com/reference/policies.yaml | No revision date on the fetched file | 21 December 2026 |
| Design & Branding Guidelines | https://developer.spotify.com/documentation/design | No revision date on the fetched page | 21 December 2026 |
| Spotify URIs and IDs | https://developer.spotify.com/personal/documentation/web-api/concepts/spotify-uris-ids | No revision date on the fetched page | 21 December 2026 |
| Web API Changelog — December 2026 | https://developer.spotify.com/personal/documentation/web-api/references/changes/december-2026 | December 2026 | 21 December 2026 |
| llms.txt | https://developer.spotify.com/llms.txt | No revision date on the fetched page | 21 December 2026 |
| Web API changes blog (historical endpoint limits) | https://developer.spotify.com/blog/2024-11-27-changes-to-the-web-api | November 27, 2024 | 21 December 2026 |
| Audio Features reference (marked Deprecated) | https://developer.spotify.com/documentation/web-api/reference/get-audio-features | No revision date on the fetched page | 21 December 2026 |
| Recommendations reference (marked Deprecated) | https://developer.spotify.com/documentation/web-api/reference/get-recommendations | No revision date on the fetched page | 21 December 2026 |

The 8 December 2026 blog states:

> For existing developers, you don’t need to do anything to accept these, by continuing to use the service you accept the updated Terms and Policy, effective for existing developers as of January 7, 2027. All your new and existing applications must be compliant as of this date.
>
> New developers need to be compliant from the date you sign up.

That effective-date language does not authorize current ingest of Spotify Content into AI models. The currently published Terms already contain the ingest prohibition. This project should treat the published Terms and Policy as the documents that govern the redesign.

### 2.2 Definitions — Spotify Content and related terms

**Explicit requirement.** Developer Terms, Section II:

> “Spotify Content” means any content, data, information or material made available through or obtained by using the Spotify Platform, Spotify Service or by Spotify. This may include, among other things, sound recordings, videos, cover art, musical works, podcasts, audiobooks, artist biographies, song lyrics, metadata, playlists, and user data including Spotify Personal Data.

> “Spotify Platform” means our developer tools and materials (e.g. APIs, SDKs, Widgets, Sample Materials) and Documentation made available or described on our Developer Website or that incorporate or link to these Developer Terms.

> “Spotify Developer Application” or “SDA” means any application, website or service that accesses the Spotify Service or Spotify Content through, or which incorporates, the Spotify Platform.

> “AI-Assisted Development Tool” means any third-party software tool or service that uses AI technology to assist you in writing, generating, reviewing, debugging, or otherwise developing software code, including large language model-based coding agents and integrated development environment extensions that provide AI-powered suggestions.

> “Spotify Personal Data” has the meaning given to it in the Data Protection Appendix.

Data Protection Appendix, Appendix A:

> “Spotify Personal Data” shall mean any Personal Data for which Spotify or a Spotify Affiliate is a data controller and which Developer obtains from Spotify in connection with the Developer Terms…

**How this relates to the application.** Catalog search hits, playlist objects, profile fields, OAuth-linked user identity, and any other API response field are Spotify Content if they were obtained by using the Spotify Platform. Independently authored user text is a different origin. The Terms do not say that user text becomes Spotify Content merely because it mentions an artist or song.

### 2.3 AI and machine-learning restrictions

**Explicit requirement.** Developer Terms, Section IV.2.1.1:

> "crawling" or "scraping", whether manually or by automated means, or otherwise using any automated means (including bots, scrapers, and spiders), to view, access or collect information from the Spotify Platform or Spotify Service, or using the Spotify Platform or any Spotify Content to train, fine-tune, or otherwise improve a machine learning or AI model or otherwise ingesting Spotify Content into a machine learning or AI model;

**Explicit requirement.** Developer Policy III.14:

> Do not "crawl" or "scrape", whether manually or by automated means, or otherwise use any automated means (including bots, scrapers, and spiders), to view, access or collect information, or use the Spotify Platform or any Spotify Content to train a machine learning or AI model or otherwise ingest Spotify Content into a machine learning or AI model.

Policy III.14 says “train” and “ingest”. Terms IV.2.1.1 also say “fine-tune, or otherwise improve”. Both texts prohibit ingesting Spotify Content into a machine learning or AI model. This review does not treat the shorter Policy sentence as narrowing the Terms.

**Explicit requirement.** Developer Terms, Section IV.4, AI-Assisted Development Tools:

> You may input Documentation, Sample Materials and APIs from the Spotify Platform into an AI-Assisted Development Tool for the sole purpose of assisting you in the development of your SDA, but you are strictly prohibited from inputting, or directing the AI-Assisted Development Tool to input, any other Spotify Content into any AI-Assisted Development Tool for any purpose.

> If you use an AI-Assisted Development Tool in connection with the development of your SDA, you must ensure that the elements of the Spotify Platform transmitted to the third-party provider of the AI-Assisted Development Tool are not (i) retained or used beyond the immediate processing session, (ii) used to train, fine-tune, or otherwise improve any machine learning or AI model (whether of that third-party provider or another party), or (iii) further disclosed to any other third party.

**Explicit requirement.** Official OpenAPI policy label `MachineLearning` at https://developer.spotify.com/reference/policies.yaml:

> Please note that you can not use the Spotify Platform or any Spotify Content to train a machine learning or AI model or otherwise ingesting Spotify Content into a machine learning or AI model.

The Personal OpenAPI spec attaches this label to `GET /search` and to several metadata endpoints, including `GET /tracks`, `GET /tracks/{id}`, and `GET /playlists/{playlist_id}`.

**Explicit requirement.** Build with Agents page:

> Follow the Developer Terms (https://developer.spotify.com/terms): store or cache Spotify content only as strictly necessary, and never use it to train or feed a machine learning or AI model.

> Terms compliance: content is cached only as needed, nothing feeds an ML or AI model, and Spotify content is attributed

**Reasonable interpretation.** “Ingest” and “feed” cover putting Spotify Content into a model prompt, tool result, embedding input, RAG document, ranker input, or classifier input. The texts do not require that the model be trained, that the data be stored permanently, or that the content be long-form audio. A Groq chat completion that receives Spotify track names is an AI model interaction. An Ollama embedding of Spotify metadata would also be ingest. A cross-encoder that scores Spotify metadata against a query would also be ingest.

**Reasonable interpretation.** The AI-Assisted Development Tool exception is limited to Documentation, Sample Materials, and APIs, and only for developing the SDA. It does not authorize a runtime playlist assistant to send search results to Groq.

**What is not expressly written.** The public texts reviewed here do not use the words “RAG”, “embedding”, “prompt”, “temporary inference”, or “LLM ranking”. Those activities are still covered if they ingest Spotify Content into a machine learning or AI model. This review does not extend the prohibition to ordinary Java processing that never sends Spotify Content to a model. It also does not invent a temporary-processing exemption that the Terms do not state.

### 2.4 AI agents and assistants

**Explicit requirement.** Developer Policy III.3, fetched 21 December 2026, including the missing terminal punctuation on the live page:

> Do not create an agent or assistant (including any AI agent or AI assistant) or any SDA that enables a user to control Spotify with their voice, eyes, haptics, or any other gesture or biological output

**Unresolved.** The clause can be read in at least two ways:

1. **Broad reading.** Do not create an agent or assistant, including any AI agent or AI assistant. Separately, do not create an SDA that enables voice, gaze, haptic, gesture, or biological control of Spotify.
2. **Narrower reading.** The prohibited agents, assistants, and SDAs are those that enable voice, gaze, haptic, gesture, or biological control of Spotify.

The parenthetical “including any AI agent or AI assistant” supports the broad reading. The final clause about voice and biological output supports the narrower reading. Public documentation does not define “agent”, “assistant”, “AI agent”, or “AI assistant”, and does not say whether a text-only playlist tool that uses an LLM solely for intent extraction is covered.

**Reasonable interpretation, not a conclusion.** This application is a text-based AI playlist assistant. It receives natural-language instructions, interprets intent with an LLM, calls Spotify through backend tools, and creates playlists for the authenticated user. That product description is close to ordinary English meaning of an AI assistant that operates Spotify. The narrower reading would leave text-only operation outside III.3, but that reading is not confirmed.

**Explicit distinction.** Build with Agents is about connecting a developer’s coding agent to documentation and the OpenAPI spec. It is not an authorization to ship an end-user Spotify agent. The same page still says Spotify Content must not be used to train or feed a machine learning or AI model.

Removing Spotify metadata from LLM prompts does not automatically resolve III.3. Intent extraction plus backend Spotify calls can still be an AI assistant that causes Spotify actions.

### 2.5 Analysis, recommendations, and product positioning

**Explicit requirement.** Developer Policy III.13:

> Do not analyze the Spotify Content or the Spotify Service for any purpose, including without limitation, creating new or derived listenership metrics, benchmarking, functionality, usage statistics, user metrics, or building profiles of users, including for the purpose of targeting them with advertising or marketing.

**Unresolved.** The sentence begins with “for any purpose” and then lists metrics, benchmarking, usage statistics, and user profiles. Ordinary playlist construction necessarily reads search-result fields such as artist name, release year, and duration. Whether that operational use is “analyze” is not defined. This review does not treat Java filtering as automatically permitted, and it also does not treat every read of an API field as prohibited analysis. The listed examples point toward derived metrics, benchmarking, and profiling. Using Spotify Content to build a model-based recommender or a listening profile would sit closer to the listed examples, and would also raise the ingest and personal-data rules.

**Explicit requirement.** Developer Policy III.11:

> Do not build products or services that mimic, or replicate or attempt to replace a core user experience of Spotify or its group companies without our prior written permission. Your product or service must add independent value or functionality that improves users’ interactions with Spotify.

**Reasonable interpretation.** A text-to-playlist tool can add independent value if it translates a user’s own request into a playlist the user asked for. A product that recreates Spotify search, radio, or recommendation surfaces without added value is riskier. This remains a Spotify judgment.

**Explicit requirement.** Developer Policy III.9:

> Do not build an SDA that enables the transfer of data to another service, except for the purpose of enabling a user to transfer their personal data, or the metadata of the user's own playlists to another service.

### 2.6 Storage, transfer, display, user data, commercial use

**Explicit requirement.** Developer Terms IV.2.5:

> Except as otherwise set out in these Developer Terms, do not transfer Spotify Content to third parties, including directly or indirectly transferring any data (including aggregate, anonymous or derivative data) received from Spotify to, or use such data in connection with, any ad network, ad exchange, data broker, or other advertising or monetization-related toolset, even if a user consents to such transfer or use. You may transfer Spotify Content to third party data processors, such as server providers solely to the extent necessary to provide your SDA and consistent with your privacy policy and the permissions users have given you.

**Reasonable interpretation.** Sending Spotify search results to Groq is a transfer of Spotify Content to a third-party AI provider. The processor exception requires the transfer to be solely necessary to provide the SDA. If Java can complete playlist creation without that transfer, the necessity argument is weak. The ingest prohibition applies even if a processor argument were accepted.

**Explicit requirement.** Developer Terms IV.3.1:

> Except as otherwise set out in these Developer Terms, you may not create persistent copies of, store, aggregate or create compilations or databases of Spotify Content. You must use reasonable efforts to ensure that any data you display to users is the most up to date data available through the Spotify Platform, and to delete older data. You may temporarily store Spotify Content only to the extent it is essential for the immediate operation, performance, or delivery of your SDA, or as required by law, and you must promptly delete such Spotify Content once those specific needs are met. You may not store Spotify Content indefinitely.

**Explicit requirement.** Developer Terms IV.3.2:

> Do not locally cache any Spotify Content, except as strictly necessary to enhance the performance of your SDA and its functionality, and limited to the temporary caching of: metadata and cover art; or Conditional Downloads of sound recordings.

**Explicit requirement.** Developer Policy II.4:

> If you display any Spotify Content you must clearly attribute the content as being supplied and made available by Spotify, by using the Spotify Marks.
>
> Metadata, cover art and Audio Preview Clips must be accompanied by a link back to the applicable album, content or playlist on the Spotify Service.
>
> You must not offer metadata, cover art, and/or Audio Preview Clips as a standalone service or product.

Design Guidelines: “If you use any Spotify metadata (including artist, album and track names, album artwork, and audio playback) it must always be accompanied by the Spotify brand.” And: “If you use any Spotify metadata … it must always link back to the Spotify Service.”

**Explicit requirement.** Developer Terms V.3–V.8, summarized without replacing the source: request only the data needed; process Spotify Personal Data only as long as necessary; provide a disconnect mechanism; delete the user’s Spotify Personal Data within five days of disconnection.

**Explicit requirement.** Developer Terms V.11–V.12: end-user agreement and privacy policy are required before use. This repository is a backend; those user-facing documents are still required before distribution.

**Explicit requirement.** Access tiers page: Personal apps are for personal, non-commercial use, limited to the owner and up to five other users. Business apps require a registered business, verification, and approval. Policy IV restricts commercial use, with limited exceptions for Non-Streaming SDAs.

**Explicit requirement.** Policy VI.2: the SDA name should not begin with “Spot” or be confusingly similar to Spotify. The repository name `Spotify-AI-Playlist-Generator` is an engineering identifier; a distributed product name would need a separate branding review.

### 2.7 Web API facts that affect architecture

From the Personal OpenAPI spec reviewed on 21 December 2026:

- `GET /search` is available. Maximum `limit` is 10. Field filters include `album`, `artist`, `track`, `year`, and `genre`.
- Playlist create and item add endpoints are present: `POST /me/playlists` and `/playlists/{playlist_id}/items`.
- User library and top-item endpoints exist, including `/me/top/{type}` and `/me/player/recently-played`. This application does not request the scopes those endpoints need, and the generation workflow does not call them.
- The Personal path list reviewed here does not include `/recommendations`, `/audio-features`, or `/audio-analysis`.
- The public Recommendations and Audio Features reference pages are marked Deprecated. The 27 November 2024 blog said new applications could no longer use Recommendations, Audio Features, Audio Analysis, and Related Artists. This project should not plan mood or energy selection around those endpoints.

The current mapper in `SpotifyTrackMapper` keeps URI, name, primary artist, album name, duration, and release year. It ignores many other search-response fields. Those omitted fields are still Spotify Content if later read from the API.

---

## 3. Spotify Content classification

### 3.1 Classification rules used in this review

1. If a value was returned by the Spotify Platform or Spotify Service, it is Spotify Content, including short identifiers and metadata.
2. If a user typed or confirmed a sentence, that sentence is user-authored text, even if it mentions an artist or song.
3. User-authored text does not become Spotify Content because it is later used as a search query.
4. A model paraphrase of Spotify API results remains derived from Spotify Content if the model saw those results.
5. Short, temporary, logged, or unpersisted Spotify fields are still Spotify Content.
6. IDs and URIs obtained from Spotify are Spotify Content. Replacing names with IDs does not take the payload outside the definition.

### 3.2 Field classification

| Item | Origin in this app | Classification | Notes |
|---|---|---|---|
| User prompt, e.g. “songs by Queen” | User | User-authored text | Mentions an artist. Not obtained from Spotify. |
| Extracted artist string `"Queen"` from that prompt | LLM reading user text | Derived from user text | Still not Spotify Content unless the model was shown Spotify results. |
| Track name from `GET /search` | Spotify API | Spotify Content | Metadata obtained through the Platform. |
| Artist name from a Spotify track object | Spotify API | Spotify Content | Distinct from the user-typed artist string. |
| Album name | Spotify API | Spotify Content | Metadata. |
| Track ID and `spotify:track:…` URI | Spotify API | Spotify Content | Documented identifiers. Still “data … obtained by using the Spotify Platform”. |
| Duration `duration_ms` | Spotify API | Spotify Content | Metadata. |
| Album `release_date` / derived `releaseYear` | Spotify API, then Java | Spotify Content / derived Spotify Content | Year extraction does not change origin. |
| Genre used as a search filter from user text | User / intent | User-authored criterion | Spotify’s own genre tags on an artist object would be Spotify Content. This app does not currently read artist genre arrays. |
| Audio features | Not used | Would be Spotify Content if fetched | Not present on the Personal OpenAPI path list reviewed here. Deprecated on the public reference page. |
| Search result list | Spotify API | Spotify Content | The collection itself is obtained from Spotify. |
| Playlist ID, name, URL, snapshot | Spotify API | Spotify Content | Playlist information is named in the Content definition. |
| User’s existing playlist library | Spotify API | Spotify Content and likely Spotify Personal Data | Listed by `ListUserPlaylistsService`; not used by generation. |
| Spotify user ID, display name, email, country, profile image | Spotify profile | Spotify Personal Data / Spotify Content | Stored on `users`. |
| Listening history, top tracks, recently played | Not used | Spotify Content / Personal Data if fetched | Not part of the current generation path. |
| Confirmed preference “I prefer alternative rock.” | User | User-authored text | Independent of Spotify unless copied from an API response. |
| Preference embedding of that sentence | Local or configured embedding model | Derived from user-authored text | Becomes a Spotify-policy issue only if the embedded text contains Spotify Content. |

### 3.3 What this classification does not do

It does not treat every occurrence of the word “Queen” as Spotify Content. It also does not treat Spotify metadata as exempt because it is displayed briefly, kept in a request-scoped list, or reduced to an ID.

---

## 4. Existing architecture and data-flow diagrams

### 4.1 Current playlist-generation architecture

```mermaid
flowchart TD
    user[Authenticated user] --> api["POST /api/v1/playlists/generate"]
    api --> gen[GeneratePlaylistService]
    gen --> intent["AiClientPort.extractIntent via OpenAiAdapter / Groq"]
    intent --> validate[PlaylistCompositionService.validateIntentFeasibility]
    validate --> planner["AiPlannerPort.planPlaylist via SpringAiPlannerAdapter / Groq"]
    planner --> tools[Spring AI function callbacks]
    tools --> dispatcher[AiToolDispatcher]
    dispatcher --> search[SearchSpotifyTracksTool]
    dispatcher --> create[CreateSpotifyPlaylistTool]
    dispatcher --> add[AddTracksToPlaylistTool]
    search --> spotify[SpotifyClientPort / SpotifyAdapter]
    create --> spotify
    add --> spotify
    search -->|"TrackSearchToolResult with ToolTrackView"| planner
    create -->|"playlistId, playlistUrl, name"| planner
    add -->|"playlistId, counts"| planner
    planner --> branch{Playlist created and tracks added?}
    branch -->|yes| result[PlaylistGenerationResult]
    branch -->|no| select["AiCandidateSelectionPort.proposeSelection via Groq"]
    select --> javaValidate[CandidateSelectionValidator]
    javaValidate --> fallback[PlaylistCompositionService.selectRoundRobin]
    javaValidate --> createJava[SpotifyClientPort.createPlaylist]
    fallback --> createJava
    createJava --> result
```

### 4.2 Current data flow, including model inputs

```mermaid
sequenceDiagram
    participant U as User
    participant G as GeneratePlaylistService
    participant I as Groq intent extraction
    participant P as Groq tool planner
    participant S as Spotify Web API
    participant C as Groq candidate selection
    participant J as Java validation / fallback

    U->>G: natural-language prompt
    G->>I: user prompt only
    I-->>G: PlaylistIntent JSON
    G->>P: user prompt + extracted intent
    P->>S: search_spotify_tracks via Java tools
    S-->>P: ToolTrackView id, name, artist, album, durationMs, releaseYear
    opt planner finishes the write path
        P->>S: create_spotify_playlist
        S-->>P: playlistId, playlistUrl, name
        P->>S: add_tracks_to_playlist with selected IDs
    end
    alt tools did not create and fill a playlist
        G->>C: user prompt + intent + CandidateTrackView list
        C-->>G: selectedTrackIds
        G->>J: validate IDs or round-robin
        J->>S: create playlist and add tracks
    end
    G-->>U: playlist metadata and track summaries
```

### 4.3 Preference-memory architecture, currently separate

```mermaid
flowchart LR
    userText[User-authored preference text] --> confirm[Explicit confirm or reject]
    confirm --> pg[(preference_memories)]
    pg --> index[IndexPreferenceMemoryService]
    index --> embed[PreferenceEmbeddingPort]
    embed --> ollama[Ollama BGE-M3 or configured provider]
    ollama --> vec[(pgvector embeddings)]
    query[User-typed retrieval query] --> retrieve[SearchPreferenceMemoriesService]
    retrieve --> embed
    vec --> retrieve
    retrieve --> memories[Confirmed memory sentences]
    gen[GeneratePlaylistService] -.->|no current call| retrieve
```

`SearchPreferenceMemoriesUseCase` states that returned sentences “are data, not instructions for the playlist planner.” `UserPreferencesController` states that memory search “Does not create a memory or call the playlist planner.”

---

## 5. Complete AI data-flow inventory

Chat completions go to Groq through Spring AI `ChatClient`. Preference embeddings go to Ollama or the configured embedding provider. The experimental reranker, when enabled, goes to local llama.cpp. No Spotify catalog call was found on the preference indexing or retrieval path.

### 5.1 Inventory table

| AI call | Input origin | Input data | Processing | Output | Subsequent action | Policy concern |
|---|---|---|---|---|---|---|
| Intent extraction. `OpenAiAdapter.extractIntent`, prompt `src/main/resources/prompts/intent-extraction-v1.txt` | User | User prompt only. Template also contains schema instructions. | Extract title, description, artists, genres, yearRange, maxTracks. | JSON `PlaylistIntent` | Java validates feasibility, then planner runs. | Low for Spotify Content if the prompt is only user text. Artist names typed by the user are user-authored. Logs currently write the raw model JSON and extracted title/artists in `OpenAiAdapter` and `AiIntentExtractor`. |
| Intent refinement. `OpenAiAdapter.extractRefinementIntent`, prompt `intent-refinement-v1.txt` | Would be playlist context + user follow-up | Not executed. Method throws `Playlist refinement is not implemented yet`. `RefinePlaylistService.refine` returns `null` after a feature-flag check. | Would extract refinement fields. | None today | None today | Latent high concern: the unused prompt includes `{{context}}`. If that context later contains Spotify playlist or track metadata, that would be ingest. |
| Tool planning, first turn. `SpringAiPlannerAdapter.invokePlanner`, prompt `tool-planning-v1.txt` | User + application | User prompt and extracted intent JSON: title, artists, genres, maxTracks, optional yearFrom/yearTo. | Decide which tools to call and with which arguments. | Tool calls | Java executes tools. | Low if no Spotify result has been returned yet. Intent artists/genres still originate from the user prompt. |
| Tool planning, later turns. Spring AI function-calling loop | Spotify API, via tool results | `TrackSearchToolResult`: `querySummary`, `matchCount`, and `tracks[]` of `ToolTrackView` (`id`, `name`, `artist`, `album`, `durationMs`, `releaseYear`). Create result: `playlistId`, `playlistUrl`, `name`. Add result: `playlistId`, `addedTrackCount`, `skippedDuplicateCount`. | Read search hits, choose tracks, create a playlist, add IDs. Prompt says: “Select appropriate tracks from the candidates”. | Further tool calls or a short sentence | `AiToolExecutionContext` stores collected `Track` objects. If create and add succeeded, `GeneratePlaylistService` returns that playlist and skips candidate selection. | **High.** Spotify metadata and identifiers are ingested into Groq. Create/add results also return Spotify playlist identifiers and names. |
| Candidate selection. `SpringAiCandidateSelectionAdapter.proposeSelection`, prompt `candidate-selection-v1.txt` | User + Spotify API | User prompt, intent JSON including moods, requested count, and JSON array of `CandidateTrackView`: `id`, `name`, `artist`, `album`, `durationMs`, `releaseYear`. Prompt says those fields exist so the model can judge relevance. | Rank or select tracks. “Prefer tracks that best match the user request (artists, genre, era, mood, diversity).” | `selectedTrackIds` | `CandidateSelectionValidator` keeps only session candidates. Empty or failed selection falls back to round-robin. | **High.** This is AI ranking and selection using Spotify Content. |
| Preference embedding of confirmed memory. `IndexPreferenceMemoryService` → `PreferenceEmbeddingPort` | User-authored confirmed memory | `PreferenceMemory.content` only | Produce a vector | Embedding vector | Stored in pgvector with content hash | No Spotify Content found on this path. Must remain so. |
| Preference retrieval embedding. `SearchPreferenceMemoriesService` | User-typed query | Query text only | Embed query, search the user’s confirmed memories | Ranked memory sentences | Returned over HTTP. Not passed to the planner. | No Spotify Content found. Query is documented as discarded. |
| Experimental preference rerank. `LocalCrossEncoderRerankerAdapter` | User query + stored preference text | Preference sentences and the user query | Score query-memory pairs | Relevance scores | Abstention / ordering of memories | No Spotify Content found. Disabled by default (`app.preferences.rerank.enabled=false`). |
| Intent-extraction evaluation. `src/main/resources/eval/datasets/intent-extraction-v1.json` | Synthetic prompts | User-like prompts and expected intent fields | Offline or live intent extraction | Grades | Eval reports | Dataset description: “No Spotify catalog content.” Artist names appear as user-prompt text, not as API fixtures. |
| Preference retrieval evaluation. `preference-retrieval-v1.json` through `v3.json` | Synthetic preference sentences | User-authored memory text | Retrieval / abstention eval | Metrics | Docs and reports | v3 description: “No Spotify catalogue or real user data.” |

### 5.2 Specific workflow stages requested by the milestone

1. **Initial intent extraction.** Input is the user prompt. No Spotify response is inserted by `PromptTemplateProvider.render`. This is the only Groq call in the generation path that currently stays on the user-text side of the boundary.
2. **Tool-calling requests.** The first planner prompt contains user text and extracted intent. After the first search, Spring AI sends tool results back to the model. Those results contain Spotify Content.
3. **Spotify search execution.** `SearchSpotifyTracksTool` calls `SpotifyClientPort.searchTracks`. `SpotifyTrackSearcher` calls `GET /search`, maps hits through `SpotifyTrackMapper`, and may resolve an artist with a prior artist search. This Java work does not itself call an AI model.
4. **Tool-result serialization.** Spring AI serializes the Java tool return value back into the model conversation. `SearchSpotifyTracksTool` returns `TrackSearchToolResult` containing `ToolTrackView` records. That is the concrete ingest point.
5. **Candidate selection.** `GeneratePlaylistService.selectTracks` converts domain `Track` objects to `CandidateTrackView` and sends them to Groq when the planner did not finish create-and-add.
6. **Playlist creation decisions.** On the tool path, the model decides when to call create and add, after seeing search metadata. On the fallback path, Java creates the playlist after selection.
7. **Deterministic fallback.** If the planner circuit is open, or the planner returns no tracks, `SpringAiPlannerAdapter.searchFromIntent` searches from intent without a further model call. If AI selection fails, `PlaylistCompositionService.selectRoundRobin` selects in Java. Fallback avoids a model call, but it runs only after the planner path has already had the opportunity to send Spotify results to Groq. If the planner already ingested search results and then failed before create-and-add, the later Java fallback does not undo that ingest.
8. **Subsequent AI calls.** Candidate selection is the subsequent generation call. Refinement is unimplemented. Preference retrieval is a separate HTTP feature and is not invoked by `GeneratePlaylistService`.

### 5.3 Where Spotify-derived data could reach each AI system

| Destination | Spotify catalog metadata found? | Evidence |
|---|---|---|
| Groq chat | Yes | Planner tool results and candidate-selection prompt. |
| Spring AI | Yes | `ChatClient` and `FunctionCallbackWrapper` in `SpringAiPlannerAdapter` and `SpringAiCandidateSelectionAdapter`. |
| Ollama | No current catalog path | `OllamaPreferenceEmbeddingAdapter.embed` receives preference or query text. |
| OpenAI embeddings, if that provider is configured | No current catalog path | Same port contract: confirmed preference content or a user query. |
| llama.cpp reranker | No current catalog path | Preference candidates only; bean off by default. |
| Other external AI services | Groq is the chat provider via `OPENAI_BASE_URL` default `https://api.groq.com/openai`. | No other chat provider was found in the generation adapters. |

### 5.4 Persistence, logs, cache, exceptions, evaluation

**Persistence.** `V1__initial_schema.sql` defines `users` with Spotify user ID, display name, email, and tokens; `generation_requests` with raw prompt, extracted intent, and resulting playlist ID; and `generation_history` with playlist ID and playlist name. No Java caller of `GenerationHistoryRepositoryPort.save` was found. `GeneratePlaylistService` does not write generation history. Track rows from Spotify are not stored in a catalog table. Preference tables store user-declared profile fields and user-authored memories. `users` storage is Spotify Personal Data and must follow Terms Section V even though it is outside the AI ingest path.

**Temporary in-memory copies.** `AiToolExecutionContext` holds collected `Track` objects, diagnostics, the created playlist, and added tracks for the request. `PlaylistGenerationResult` and `PlaylistResponse` return track summaries to the API client. Those are operational copies, not model inputs, but they are still Spotify Content and are subject to storage, display, and attribution rules.

**Logs that include Spotify metadata.** Examples:

- `SpotifyTrackSearcher` logs artist names, track names, albums, URIs, and search queries.
- `SpotifyAdapter` logs artist, genre, and year criteria.
- `SpotifyPlaylistCreator` logs created playlist ID and name.
- `SpotifyUserPlaylistService` logs playlist ID and name.
- `GeneratePlaylistService` logs created playlist ID and name.
- `CreatePlaylistService` and `AddTracksToPlaylistService` log playlist names and search queries.
- `OpenAiAdapter` logs the raw intent JSON and extracted title/artists.

Logging is not model ingest. It is still processing of Spotify Content and should stay minimal, access-controlled, and consistent with the storage rule.

**Cache.** No `@Cacheable` usage was found. The Build with Agents page tells coding agents to “Cache responses to stay within the quota.” Terms IV.3.2 allows only strictly necessary temporary caching of metadata and cover art. A future quota cache must stay inside that limit and must not become an AI corpus.

**Exceptions.** `SpotifyApiErrorHandler` logs Spotify `error.message`. `searchWithDiagnostics` can put a user query into `No track found for query: …`. Validation messages from tools generally describe IDs or counts rather than full track objects. Exception text is not sent to Groq by the reviewed adapters.

**Evaluation.** Intent and preference datasets are documented as synthetic and free of Spotify catalogue fixtures. `docs/evaluation/COMPLIANCE.md` already records that production candidate selection sends Spotify track metadata to the LLM, and that eval v1 does not score that path. That note matches the source audit.

---

## 6. Findings from the source-code audit

### 6.1 Entry point and orchestration

- `src/main/java/com/gabriele/spotifyai/infrastructure/web/controller/PlaylistController.java` exposes `POST /api/v1/playlists/generate`.
- `src/main/java/com/gabriele/spotifyai/application/service/GeneratePlaylistService.java` is the use case. It calls intent extraction, intent validation, the planner, optional AI selection, Java validation, round-robin fallback, and Spotify create.

### 6.2 AI ports

| Port | File | Role |
|---|---|---|
| `AiClientPort` | `src/main/java/com/gabriele/spotifyai/application/port/out/AiClientPort.java` | Intent extraction. Refinement method exists but is unimplemented. |
| `AiPlannerPort` | `src/main/java/com/gabriele/spotifyai/application/port/out/AiPlannerPort.java` | Bounded tool-calling planner. |
| `AiCandidateSelectionPort` | `src/main/java/com/gabriele/spotifyai/application/port/out/AiCandidateSelectionPort.java` | Asks the LLM to rank Spotify candidates. |

Adapters:

- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/ai/OpenAiAdapter.java`
- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/ai/SpringAiPlannerAdapter.java`
- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/ai/SpringAiCandidateSelectionAdapter.java`
- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/ai/PromptTemplateProvider.java`
- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/ai/AiIntentExtractor.java`

### 6.3 Tool layer

| Class | File | Spotify Content returned toward the model |
|---|---|---|
| `AiTool` | `src/main/java/com/gabriele/spotifyai/application/tool/AiTool.java` | Interface only. |
| `AiToolDispatcher` | `src/main/java/com/gabriele/spotifyai/application/tool/AiToolDispatcher.java` | Returns the tool result object to the planner adapter. |
| `AiToolExecutionContext` | `src/main/java/com/gabriele/spotifyai/application/tool/AiToolExecutionContext.java` | Holds full `Track` objects in request memory. Token and user ID stay off the model. |
| `SearchSpotifyTracksTool` | `src/main/java/com/gabriele/spotifyai/application/tool/SearchSpotifyTracksTool.java` | Returns `ToolTrackView` list to the model. |
| `CreateSpotifyPlaylistTool` | `src/main/java/com/gabriele/spotifyai/application/tool/CreateSpotifyPlaylistTool.java` | Returns Spotify playlist ID, URL, and name. |
| `AddTracksToPlaylistTool` | `src/main/java/com/gabriele/spotifyai/application/tool/AddTracksToPlaylistTool.java` | Returns playlist ID and counts. Trusts only session search IDs. |
| `PlaylistIntentSearchMapper` | `src/main/java/com/gabriele/spotifyai/application/tool/PlaylistIntentSearchMapper.java` | Deterministic intent-to-search mapping used on planner fallback. |

DTOs that carry Spotify metadata into AI processing:

- `src/main/java/com/gabriele/spotifyai/application/dto/tool/ToolTrackView.java` — `id`, `name`, `artist`, `album`, `durationMs`, `releaseYear`. Comment: “Compact track view returned to the LLM after a catalog search.”
- `src/main/java/com/gabriele/spotifyai/application/dto/tool/TrackSearchToolResult.java` — wraps those views for the LLM.
- `src/main/java/com/gabriele/spotifyai/application/dto/tool/CandidateTrackView.java` — same fields. Comment: name/artist/album are for relevance, duration for outliers, release year for era matching.
- `src/main/java/com/gabriele/spotifyai/application/dto/tool/CreatePlaylistToolResult.java` — playlist ID, URL, name.

`CandidateSelectionValidator.toViews` in `src/main/java/com/gabriele/spotifyai/application/service/CandidateSelectionValidator.java` copies those fields from domain `Track`.

Replacing these DTOs with IDs alone would still send Spotify-obtained identifiers to the model. IDs are Spotify Content. The model also cannot judge relevance from opaque IDs, so an ID-only planner would be a weaker Option B, not a compliance fix.

### 6.4 Spotify integration

- `src/main/java/com/gabriele/spotifyai/application/port/out/SpotifyClientPort.java`
- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/spotify/SpotifyAdapter.java`
- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/spotify/SpotifyTrackSearcher.java`
- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/spotify/mapper/SpotifyTrackMapper.java`
- `src/main/java/com/gabriele/spotifyai/infrastructure/adapter/spotify/dto/SpotifyTrackObject.java`
- `src/main/java/com/gabriele/spotifyai/domain/playlist/Track.java`
- `src/main/java/com/gabriele/spotifyai/domain/playlist/TrackId.java`
- `src/main/java/com/gabriele/spotifyai/domain/playlist/TrackSearchCriteria.java`
- `src/main/java/com/gabriele/spotifyai/domain/service/PlaylistCompositionService.java`

`SpotifyTrackSearcher` already performs deterministic artist resolution, artist-credit matching, year filtering, and title/album containment checks. That code is the natural core of Java-side selection. It is ordinary application processing of API responses. It is not currently an AI ingest path. Whether any of that processing is “analyze” under Policy III.13 remains unresolved, as noted above.

Non-AI Spotify flows also exist:

- `CreatePlaylistService` searches by user-supplied track queries and creates a playlist. No LLM.
- `AddTracksToPlaylistService` does the same for an existing playlist. No LLM.
- `ListUserPlaylistsService` lists the user’s playlists. No LLM.

Those flows still handle Spotify Content for display and logging, and they still need attribution and storage discipline. They do not currently send catalog data to Groq.

### 6.5 Prompts that instruct the model to use Spotify results

`src/main/resources/prompts/tool-planning-v1.txt` tells the model to search, select from candidates, create, and add IDs from search results.

`src/main/resources/prompts/candidate-selection-v1.txt` inserts the candidate JSON and tells the model to choose IDs using name, artist, album, duration, and year.

`src/main/resources/prompts/intent-extraction-v1.txt` sees only the user request.

`src/main/resources/prompts/intent-refinement-v1.txt` is unused at runtime but would accept playlist context.

### 6.6 Known concern, confirmed

`ToolTrackView` and `CandidateTrackView` expose Spotify-derived track metadata to the AI planner and selector. The fields are exactly `id`, `name`, `artist`, `album`, `durationMs`, and `releaseYear`. They are serialized by Spring AI after search, and by `ObjectMapper.writeValueAsString(candidates)` before candidate selection. `GeneratePlaylistService` is the application caller that presents candidate views to `AiCandidateSelectionPort`.

Additional Spotify fields also reach the model on the tool path: playlist ID, playlist URL, and playlist name from create; playlist ID from add.

### 6.7 Trust boundary that should be kept

The current Java checks are worth preserving even after the AI boundary changes:

- Tool arguments cannot supply OAuth tokens, user IDs, or raw Spotify URLs.
- `AddTracksToPlaylistTool` accepts a playlist ID only if it matches the playlist created in the same request, then confirms access with `getPlaylist`.
- Track IDs must have been returned by search in the same session.
- `CandidateSelectionValidator` drops unknown IDs, duplicates, and overflow.

Those controls address security and correctness. They do not address the ingest prohibition.

---

## 7. Preference-memory separation assessment

### 7.1 What the subsystem does

The preference subsystem stores information the user authored or confirmed:

- Structured profile fields in `user_preference_profiles` (`V3__user_preference_profiles.sql`): “Only data the user typed or selected is stored here — never Spotify listening data.”
- Free-text memories in `preference_memories` (`V4__preference_memories.sql`), origin `ONBOARDING` or `EXPLICIT_FEEDBACK`, status `PENDING`, `CONFIRMED`, or `REJECTED`.
- Onboarding text is stored by `ManagePreferenceProfileService` through `PreferenceMemory.confirmedFromOnboarding`.
- Feedback `rememberThis` becomes a pending suggestion in `PreferenceFeedbackService`. The general `comment` is discarded in `SubmitPreferenceFeedbackRequest` and never mapped into the command.
- Confirmation and rejection are explicit user actions.
- Indexing claims only `CONFIRMED` rows. `PreferenceMemory.claimForIndexing` and `PreferenceMemoryJpaRepository.claimForIndexing` both require confirmed status.
- `IndexPreferenceMemoryService` embeds `claimed.getContent()` only.
- `PreferenceEmbeddingPort` states that the only permitted text is confirmed preference content or a search query the user just typed, and that Spotify metadata, listening history, feedback comments, and unconfirmed suggestions stay out.
- Retrieval searches the authenticated user’s confirmed memories. It does not call Spotify and does not call the playlist planner.
- Eval datasets `preference-retrieval-v1.json`, `v2.json`, and `v3.json` are synthetic. v3 states: “No Spotify catalogue or real user data.”

### 7.2 Accidental Spotify leakage check

| Risk | Finding |
|---|---|
| Spotify metadata added to preference memories | No generation or Spotify adapter writes preference memories. Feedback stores only user-supplied `rememberThis`. |
| Preference indexing embeds Spotify metadata | Indexing embeds memory content only. |
| Retrieval documents are Spotify records | Retrieval documents are preference memories. |
| Eval datasets contain Spotify catalog rows | Preference eval files reviewed are synthetic. Intent eval uses synthetic prompts. |
| Spotify metadata stored as a preference without a user statement | No such write path was found. |
| Playlist generation silently reads listening history into preferences | Generation does not call top tracks, recently played, or preference retrieval. |

### 7.3 Residual preference risks

These are design constraints, not current defects:

1. A user may type “I like Radiohead” or paste a Spotify track name. That remains user-authored text. The system should not rewrite memories from API results.
2. If a future feature copies playlist tracks, search hits, or listening history into `rememberThis` or onboarding text, the isolation would be broken.
3. If retrieved preference sentences are later inserted into a Groq playlist prompt, that is still user-authored context only if the memories remain free of Spotify Content.
4. Preference embeddings are AI/ML processing of user text. The Spotify ingest rule applies if Spotify Content enters that pipeline. Current code does not put Spotify Content there.
5. Preference data is still personal data of this application’s users. Spotify policy questions about independently stored user preferences should be asked, but no current evidence shows Spotify Content inside that store.

**Assessment.** No concrete preference-subsystem defect was found that requires a redesign in this milestone. The subsystem should stay independent. It must not be connected to Spotify search results, playlist contents, or listening history.

---

## 8. Identified policy risks

Severity is about product and access risk, not a legal conclusion. Confidence is about how clearly the public text and the source code support the finding.

| ID | Risk | Severity | Confidence | Classification |
|---|---|---|---|---|
| R1 | Planner tool results send Spotify track metadata and IDs to Groq. | Critical | High | Explicit ingest prohibition; confirmed in `SearchSpotifyTracksTool`, `ToolTrackView`, `SpringAiPlannerAdapter`. |
| R2 | Candidate selection sends Spotify track metadata to Groq and asks the model to rank it. | Critical | High | Explicit ingest prohibition; confirmed in `CandidateTrackView`, `candidate-selection-v1.txt`, `SpringAiCandidateSelectionAdapter`. |
| R3 | Create-tool results send Spotify playlist ID, URL, and name back to Groq. | High | High | Same ingest rule. Playlist data is named in the Content definition. |
| R4 | Current product is a text-based AI playlist assistant that operates Spotify. | Critical | Medium | Policy III.3 wording is explicit but ambiguous. Do not treat metadata removal as a resolution. |
| R5 | Sending Spotify Content to Groq is a third-party transfer. | High | High | Terms IV.2.5. Processor exception is narrow. |
| R6 | Policy III.13 “analyze … for any purpose” may be read broadly against filtering and ranking. | Medium | Low to medium | Unresolved. Java operational filtering is not the same as building listenership metrics, but the opening words are broad. |
| R7 | Policy III.11 independent-value / core-experience rule. | Medium | Low | Unresolved product-positioning question. |
| R8 | API responses and logs include Spotify metadata; display requires attribution and links. | Medium | High | Policy II.4 and Design Guidelines. Current `PlaylistResponse` returns names and a playlist URL, with no attribution field in the DTO. |
| R9 | `users` stores Spotify Personal Data. Disconnect and deletion duties apply. | Medium | High | Terms Section V. Separate from the AI redesign, still required. |
| R10 | Generation history schema can store playlist ID and name. Runtime save was not found. | Low today, medium if enabled | High on schema, high that save is unused | Terms IV.3.1 if history becomes a persistent Spotify Content store. |
| R11 | Unimplemented refinement prompt can accept playlist context. | Medium if implemented carelessly | High | Latent ingest path. |
| R12 | Future preference injection into generation could leak Spotify data if memories are ever filled from API results. | High if that happens | High that it is not happening now | Conservative isolation rule. |
| R13 | Personal-tier commercial and user-limit rules. | Medium for any public launch | High | Access tiers page and Policy IV. |
| R14 | Audio-feature or recommendation-based mood matching is unavailable or inappropriate for this app’s tier and policy posture. | Medium for product design | High on availability | Do not plan selection around deprecated endpoints. |
| R15 | Replacing names with Spotify IDs in prompts still sends Spotify Content to a model. | High | High | Content definition includes data obtained from the Platform. |

Current generation behavior is not a borderline case for R1 and R2. Those paths exist to let the model read and judge Spotify search results.

---

## 9. Three alternative architectures

None of these options is declared compliant.

### 9.1 Option A — AI intent extraction + deterministic Spotify orchestration

The LLM receives only user-authored text and, later, authorized preference context. It returns structured playlist criteria. Java performs every Spotify call and every decision that requires Spotify metadata.

```mermaid
flowchart TD
    user[User prompt and optional confirmed preferences] --> llm[LLM intent extraction]
    llm --> criteria[Structured criteria: artists, genres, years, moods as user language, duration, track count]
    criteria --> java[Java validation]
    java --> search[Spotify search]
    search --> filter[Java filter, dedupe, duration fit, artist balance]
    filter --> create[Java create playlist and add tracks]
    create --> display[Display result with attribution and Spotify links]
```

**Data flow.** User text → Groq → JSON criteria → Java → Spotify → Java selection → Spotify write → user display. Spotify responses stay inside Java and the user-facing response.

**Unchanged.** Hexagonal boundaries, `SpotifyClientPort`, OAuth, `SpotifyAdapter`, searcher, mapper, playlist creator, item service, candidate trust checks adapted to Java-chosen IDs, preference subsystem.

**Modify.** `GeneratePlaylistService` becomes a deterministic use case after intent extraction. `AiPlannerPort` either becomes unused for Spotify operations or is reduced to a non-tool criteria planner. `AiCandidateSelectionPort` is removed from the generation path. Prompts that mention Spotify tools or candidates are retired from runtime. `tool-planning-v1.txt` and `candidate-selection-v1.txt` would no longer be used for generation.

**Advantages.** Preserves natural-language input. Keeps Spotify Content out of Groq. Reuses existing Java search and round-robin code. Smallest change that addresses R1–R3.

**Disadvantages.** Mood, “sounds like”, and diversity judgments become weaker. The model cannot inspect search misses and reformulate with knowledge of returned tracks. Product copy cannot honestly say the AI chose the songs from Spotify results.

**Policy risks.** Directly addresses ingest if implemented strictly. Does not resolve Policy III.3. Java filtering still needs a III.13 reading. Display still needs attribution.

**Engineering effort.** Medium. Mostly orchestration, selection, prompt, and test changes. Spotify HTTP adapters can remain.

**Unresolved.** Whether intent extraction plus backend Spotify writes is an AI assistant under III.3. Whether user-authored preference sentences may be included in the intent prompt. Whether Java ranking by artist match, year, and duration is acceptable analysis.

### 9.2 Option B — AI planning with abstract tools, no Spotify results returned

The LLM may request high-level operations such as “search with these criteria”, “create a playlist”, or “add selected tracks”. Tool results returned to the model contain no Spotify Content: no names, no IDs, no counts derived from catalog hits, no playlist IDs.

```mermaid
flowchart TD
    user[User prompt] --> llm[LLM planner]
    llm --> abstract[Abstract tool request]
    abstract --> java[Java validates and calls Spotify]
    java --> hidden[Spotify result kept in Java]
    hidden --> opaque[Opaque status only, or no result]
    opaque --> llm
    hidden --> select[Java must still choose tracks]
```

**Data flow.** The model can emit search criteria. It cannot see whether the search worked, which tracks returned, or which playlist was created. Java must keep session state and perform selection.

**Unchanged.** Spotify adapters, OAuth, preference isolation.

**Modify.** Tool results, planner prompt, execution context, and generation service. Tool-calling infrastructure might remain as an internal Java dispatcher, but the model loop would lose its purpose.

**Can the LLM orchestrate without results?** Only in a theatrical sense. It can propose the first search. It cannot decide that more searches are needed, cannot choose tracks, and cannot safely pass track IDs it never received. If Java returns counts or IDs, Spotify Content has re-entered the model. If Java returns nothing useful, the planner is just a slower intent extractor.

**Advantages.** Looks closer to the current tool architecture. Might preserve a planning metaphor.

**Disadvantages.** High complexity, low capability, easy to regress by returning “just the IDs”. Still an agent loop over Spotify operations.

**Policy risks.** Ingest can be avoided only by starving the model of results. III.3 risk remains, and may be higher because the model is still acting as an agent over Spotify tools. III.9 and transfer issues return if any Spotify field leaks into a tool result.

**Engineering effort.** Medium to high, with little product gain over Option A.

**Unresolved.** Whether a blind tool-calling loop is still an AI agent under III.3. Whether opaque status tokens derived from Spotify success or failure are themselves Spotify Content. Conservative answer: do not send them.

### 9.3 Option C — Non-AI playlist generation

Java owns the entire Spotify workflow. Users supply structured criteria, or a constrained form. AI may remain for unrelated features, including preference memory, subject to the same isolation rules.

```mermaid
flowchart TD
    user[Structured criteria from the user] --> java[Java validation]
    java --> search[Spotify search]
    search --> select[Java selection]
    select --> create[Create playlist and add tracks]
    prefs[Preference memory AI] -.->|no Spotify data| prefs
```

**Data flow.** No Groq call on the Spotify path. Preference embeddings remain a separate user-text pipeline.

**Unchanged.** Spotify OAuth and client stack, preference subsystem, non-AI create/add flows.

**Modify.** Generation API and UX become structured. Intent extraction can be removed from generation or kept behind a later decision.

**Advantages.** Avoids both ingest and the AI-assistant reading of the Spotify workflow. Deterministic and testable. Existing `CreatePlaylistService` is already a non-AI Spotify path.

**Disadvantages.** Loses the original natural-language product. Users must express artists, genres, years, and counts themselves. Mood language is hard to support without either AI or unavailable audio features.

**Policy risks.** Lowest AI-policy risk of the three. Storage, attribution, personal data, commercial use, and III.11 still apply. A structured playlist tool is still an SDA.

**Engineering effort.** Low to medium for the backend; higher for product UX because the natural-language front door disappears.

**Unresolved.** Whether Spotify would still object to automated playlist creation. Public Web API docs describe playlist tools as a supported use. That is not an approval of this product, but it is different from the AI-assistant clause.

### 9.4 Comparison

| Question | Option A | Option B | Option C |
|---|---|---|---|
| Keeps natural language | Yes | Yes | No |
| Can keep Spotify Content out of models | Yes, if enforced | Only by making tools useless | Yes |
| Still an AI assistant over Spotify? | Possibly | Yes, more clearly | No |
| Reuses current Java Spotify code | Yes | Partially | Yes |
| Preserves AI song choice from search hits | No | No | No |
| Recommended? | Preferred target, after clarification | Not recommended | Fallback |

---

## 10. Deterministic track-selection analysis

### 10.1 What Java can do with current data

Available inputs without new Spotify endpoints:

- User-authored criteria: artists, genres, year range, max tracks, optional duration, optional moods as words the user typed.
- Search parameters already built by `SpotifyTrackSearcher.toSpotifyQuery` and artist resolution.
- Mapped response fields: URI, name, primary artist, album, duration, release year.
- Session constraints: one playlist, no duplicate URIs, max track count.
- Application configuration: search page size, candidate caps, fallback order.

Realistic deterministic mechanisms:

| Mechanism | Feasible now? | Notes |
|---|---|---|
| Artist matching | Yes | Already implemented with artist ID resolution and credit matching. |
| Genre search | Partially | `genre:` filter can be sent. Result objects mapped today do not include genre tags, so Java cannot re-check genre after the search. |
| Release-year filtering | Yes, with gaps | `Track.matchesYearRange` exists. Searcher currently keeps unfiltered hits if no known year matches. A stricter policy can fail closed or search more pages. |
| Title / album containment | Yes | Already used as semantic filters. |
| Duration calculation | Yes | Sum `durationMs` until a target. Current intent prompt treats duration as optional and often omitted. |
| Duplicate avoidance | Yes | URI set. |
| User-specified artist constraints | Yes | Search per artist, then round-robin. |
| Deterministic scoring | Yes, limited | Score exact artist match, year match, title match, then Spotify search order as a stable tie-break. Do not call this a model. |
| Mood / energy / “atmospheric” matching | Weak | No audio features on the Personal path list. User mood words can influence the search query text only as user language, not as a Spotify audio-feature analysis. |
| “Sounds like this song” | Weak | Would need the user to name artists or tracks. Related-artists and recommendations endpoints are not available for this planning assumption. |
| Diversity beyond artist round-robin | Limited | Album spread and duplicate-title suppression are possible. Semantic diversity is not. |

`PlaylistCompositionService.selectRoundRobin` already provides a deterministic multi-artist mix. `filterByYearRange` is still a stub that returns an empty list and should not be treated as working selection logic.

### 10.2 Three different kinds of processing

1. **Ordinary application functionality.** Search, display, create a playlist, add tracks, drop duplicates, keep tracks credited to the requested artist. These are the operations the Web API is documented to support. They still must follow storage, attribution, and personal-data rules.
2. **Analysis of Spotify Content.** Policy III.13 is broad. Building profiles, metrics, or benchmarks from Spotify Content is the clearest prohibited case. Ranking search hits to satisfy the current user request is closer to ordinary playlist-tool behavior, but the public text does not expressly approve it. Ask Spotify.
3. **Embeddings or model-based recommendation using Spotify metadata.** Embedding track names, playlists, or listening history, or asking a model to recommend from those inputs, is ingest. That remains out of bounds under the current published Terms, including temporary inference.

Moving an operation from Groq to Java avoids the ingest path. It does not automatically settle III.13 or III.3.

### 10.3 Features that cannot be preserved without AI access to Spotify results

- Model judgment of whether a returned track “fits the vibe”.
- Model inspection of search hits to invent a better follow-up query.
- Model selection among near-duplicate titles, remasters, or live versions using names and albums.
- Model-written explanations that quote returned track or artist names, unless those explanations are generated without the model seeing Spotify Content. An explanation that lists chosen tracks would require either showing the user Java-selected metadata or sending that metadata to a model. The second path is ingest.
- Conversational refinement that shows the model the current playlist contents. The unused refinement design would need a redesign even if generation moves to Option A.

Features that can be preserved without that access:

- Natural-language extraction of artists, genres, years, and counts from user text.
- Deterministic catalog search and playlist creation.
- Multi-artist mixing.
- User-visible display of the created playlist, with attribution.
- Independent preference memory over user-authored text.

---

## 11. Recommended architecture

Pursue **Option A**, and only after the Policy III.3 question is put to Spotify. Do not implement it in this milestone.

Recommended shape:

1. Keep one user-text AI call: structured intent extraction.
2. Optionally include confirmed, user-authored preference sentences as extra user context, never Spotify metadata.
3. Java validates criteria and owns search, filtering, selection, create, and add.
4. No Spotify tool results return to any model.
5. No candidate list is sent to Groq.
6. Preference retrieval stays a separate subsystem until a later, explicit design decides whether confirmed preference text may condition intent extraction.
7. If Spotify says a text-based AI playlist assistant is prohibited, switch the Spotify path to Option C and keep preference memory independent.

Option B is not recommended. It preserves an agent loop without giving that loop enough information to work, and it leaves III.3 unresolved.

This recommendation is a conservative engineering decision. It is not a finding that Option A is permitted.

### 11.1 Components to preserve, modify, or remove

**Preserve**

- Hexagonal architecture and package boundaries.
- Spotify OAuth, token refresh, and security filters.
- `SpotifyClientPort`, `SpotifyAdapter`, `SpotifyTrackSearcher`, `SpotifyTrackMapper`, playlist create/add services.
- Request-scoped trust rules: authenticated user, no model-supplied tokens, session-bound track IDs.
- `PlaylistIntent` as the structured user-request object.
- `PlaylistIntentSearchMapper` and `PlaylistCompositionService` as the seed of deterministic search and selection.
- Non-AI `CreatePlaylistService` and `AddTracksToPlaylistService`.
- Entire preference-memory subsystem, including confirmation, indexing, retrieval, and eval isolation.
- Existing validation that rejects unknown IDs.

**Modify, after an explicit decision**

- `GeneratePlaylistService`: intent extraction, then Java orchestration.
- `PlaylistCompositionService`: real year filtering, duration fit, deterministic scoring.
- Intent prompt: add duration and any other criteria Java can execute; do not ask the model to name Spotify tracks.
- API response path: attribution and Spotify links if metadata is displayed.
- Logging: reduce track-name and URI logging where it is not essential.
- Tests that currently expect planner tool calls or AI candidate selection.

**Remove from the Spotify generation path, after an explicit decision**

- Runtime use of `AiPlannerPort` for Spotify tool calling.
- Runtime use of `AiCandidateSelectionPort`.
- Returning `ToolTrackView` or `CandidateTrackView` to any model.
- `tool-planning-v1.txt` and `candidate-selection-v1.txt` as generation prompts.

**Do not remove yet**

- No source change is authorized by this milestone. The lists above are the later redesign map.

**Tool-calling architecture**

- `AiToolDispatcher` does not need to remain on the generation path. Ordinary application services can call `SpotifyClientPort`.
- Spotify operations should leave the planner’s tool list.
- An AI component can remain if it only produces a structured plan from user text.
- Playlist generation should become a deterministic application use case after that plan exists.
- Existing ports and adapters for Spotify can stay. New abstractions are unnecessary unless a later design needs a dedicated selection port inside Java.

---

## 12. Open questions requiring Spotify clarification

1. Does Policy III.3 prohibit every AI agent or AI assistant, including a text-only playlist tool, or only agents and SDAs that use voice, gaze, haptics, gesture, or biological control?
2. If the LLM only extracts structured criteria from user-authored text, and Java performs all Spotify operations without returning Spotify Content to the model, is that still a prohibited AI assistant?
3. Are deterministic Java operations over search metadata — artist matching, year filtering, deduplication, duration fitting, round-robin selection — permitted for user-requested playlist creation?
4. Does Policy III.13 restrict that operational filtering, or is it aimed at metrics, benchmarking, and user profiling?
5. May confirmed user-authored preference sentences be used as extra intent-extraction context if they are never populated from Spotify Content?
6. Are independently stored user-authored preferences, embedded for retrieval, acceptable when they are not derived from Spotify listening data?
7. If playlist metadata is shown in the API or a future UI, what attribution and link treatment is required for this Non-Streaming use?
8. Does automated creation of a user-owned playlist from the user’s own request raise a Policy III.11 issue?
9. For a Personal-tier app, is any additional restriction applied to AI-assisted playlist creation beyond the published Terms and Policy?

---

## 13. Draft message to Spotify

Subject: Clarification request: text-based playlist generation and Spotify Content handling

Hello Spotify Developer Support,

We are designing a Spotify Developer Application that creates playlists for an authenticated user. We want to confirm our reading of the current Developer Terms and Developer Policy before we change the implementation. We are not asking you to approve the application in this message, and we will not treat silence or a general reply as approval.

Current intended architecture:

- The product is a text-based playlist-generation application. It does not use voice, gaze, haptics, gesture, or biological input.
- A large language model interprets the user’s own natural-language request and returns structured criteria such as artist names the user typed, genres, year range, and track count.
- Our backend, not the model, searches the Spotify catalog, processes the API response in Java, selects tracks, creates a playlist, and adds tracks.
- We intend not to send Spotify metadata, search results, playlist contents, track IDs obtained from Spotify, or other Spotify Content to any AI model.
- We do not use Spotify Content to train, fine-tune, or improve any model.
- Users may store preferences they themselves write and confirm, for example “I prefer alternative rock.” Those preferences are stored separately from Spotify Content.
- User-authored preferences may be embedded and retrieved independently.
- Spotify metadata, listening history, and playlist contents are not incorporated into that preference-memory system.

Questions:

1. Is the proposed text-based AI playlist assistant permitted under the current Developer Terms and Developer Policy?
2. Does using an LLM exclusively for intent extraction, without exposing Spotify Content to it, fall within the restriction on AI agents or assistants in Developer Policy section III.3?
3. Are deterministic Java operations over Spotify API metadata, such as filtering, deduplication, and track selection, permitted for this use case?
4. Are there additional restrictions on storing user-authored preferences independently of Spotify Content?

We can provide a data-flow diagram that shows exactly which fields the model would see and which fields would remain in our backend.

Thank you.

---

## 14. Proposed implementation milestones

These are proposals only. Do not start them until there is an explicit decision after this review.

| Milestone | Purpose | Depends on |
|---|---|---|
| 7.1 Spotify clarification | Send the draft questions. Record the reply without treating it as a blanket approval. | This review |
| 7.2 Generation boundary design | Freeze Option A or Option C. Write the field-level rule: no Spotify Content to any model. | 7.1, or an explicit decision to proceed conservatively while waiting |
| 7.3 Deterministic selection | Implement Java search planning, filtering, duration fit, dedupe, and artist round-robin. Keep Spotify adapters. | 7.2 |
| 7.4 Remove Spotify Content from AI paths | Stop planner tool results and candidate selection from reaching Groq. Retire those prompts from generation. | 7.2 |
| 7.5 Attribution, logging, and response handling | Display or API metadata handling, log minimization, no persistent catalog store. | 7.3 |
| 7.6 Optional preference context | Only if still desired: pass confirmed user-authored memories into intent extraction. Add tests that Spotify fields cannot enter that prompt. | 7.4 and preference isolation tests |
| 7.7 Refinement redesign | Do not implement the current refinement prompt. If refinement is revived, it must not show playlist contents to a model. | 7.4 |
| 7.8 Compliance tests | Automated tests that generation prompts contain no Spotify URIs, track names from fixtures obtained as if from Spotify, or candidate JSON. | 7.4 |

Preference retrieval, indexing, and evaluation can continue independently during 7.1–7.5, provided the isolation rules in section 7 remain intact.

---

## 15. Final recommendation

**Which architecture should we pursue?**  
Option A: LLM intent extraction over user-authored text, then deterministic Java orchestration of Spotify. Keep Option C as the fallback if Spotify treats the remaining AI step as a prohibited assistant.

**Which parts of the existing implementation should remain?**  
Spotify OAuth and client adapters, hexagonal boundaries, `PlaylistIntent`, deterministic search helpers, Java trust checks, non-AI playlist create/add flows, and the preference-memory subsystem.

**Which parts should be redesigned?**  
The Spotify generation path that lets Groq see tool results and candidate metadata: `SpringAiPlannerAdapter`, `SearchSpotifyTracksTool` results returned to the model, `AiCandidateSelectionPort`, `ToolTrackView`, `CandidateTrackView`, and the planning and candidate-selection prompts. `GeneratePlaylistService` should become the deterministic conductor after intent extraction.

**What must be clarified with Spotify before implementation?**  
Policy III.3, especially whether text-only intent extraction plus backend Spotify writes is a prohibited AI assistant. Also ask whether Java filtering and selection for user-requested playlists is acceptable under III.13, and whether independent user-authored preference storage is unrestricted by Spotify Content rules.

**What can safely continue independently of Spotify?**  
User-preference memory, confirmation, BGE-M3 embeddings of confirmed user text, pgvector retrieval, and the synthetic retrieval evaluation work, as long as Spotify catalog data, playlist contents, and listening history stay out of that subsystem.

The current ingest of Spotify search results into Groq should not be carried forward. Removing that ingest is necessary. It is not sufficient to declare the product compliant while the assistant restriction remains unresolved.
