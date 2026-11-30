# Evaluation compliance notes

## Spotify Developer Policy (relevant to AI eval)

Public policy (May 2025) restricts:

- Analyzing Spotify Content to build user profiles / listenership metrics
- Using Spotify Content to train or otherwise **ingest** into ML/AI models
- Building databases of Spotify Content beyond what is strictly necessary

## What this evaluation framework does

- Uses **synthetic** natural-language prompts authored for the dataset
- Grades **PlaylistIntent** structured fields (user-request semantics)
- Live eval calls the configured LLM provider only
- **Never** calls Spotify Web API
- **Never** mutates playlists
- **Never** uses Spotify search hits, playlist contents, or listening history as eval fixtures

## Known production gap (out of eval v1 scope)

Production **candidate selection** and **planner tool-result** loops currently send Spotify track metadata (name/artist/album) to the LLM.

Per product decision for this initiative:

- Eval v1 **does not** score that path
- Treat remediation as a **separate compliance / redesign** item (e.g. Java-only ranking or id-only payloads with legal review)

Do not “fix” candidate ranking by dumping Spotify catalog rows into evaluation datasets.
