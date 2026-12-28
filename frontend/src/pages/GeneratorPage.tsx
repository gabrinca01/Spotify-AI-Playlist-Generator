import { FormEvent, useMemo, useState } from "react";
import { generatePlaylist, submitFeedback } from "../api/client";
import { ApiError } from "../api/http";
import type { ExtractedIntent, PlaylistGenerationResponse } from "../api/types";
import { clarificationQuestion, formatDuration, listOrDash, spotifyTrackUrl } from "../lib/format";
import { loadGenerationHistory, pushGenerationHistory, type GenerationHistoryItem } from "../lib/history";

const EXAMPLES = [
  "Create a playlist with 90s alternative rock.",
  "I need an energetic 45-minute playlist for a workout.",
  "Create exactly 25 songs, including at least 3 Radiohead tracks.",
  "Make me a melancholic but energetic playlist inspired by Radiohead and Massive Attack.",
  "Create a nostalgic playlist with Italian and international music from the 2000s, avoiding remixes.",
  "Create something like my favorite band."
];

export function GeneratorPage() {
  const [prompt, setPrompt] = useState(EXAMPLES[0]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [clarification, setClarification] = useState<string | null>(null);
  const [result, setResult] = useState<PlaylistGenerationResponse | null>(null);
  const [history, setHistory] = useState<GenerationHistoryItem[]>(() => loadGenerationHistory());
  const [satisfied, setSatisfied] = useState(true);
  const [comment, setComment] = useState("");
  const [rememberThis, setRememberThis] = useState("");
  const [feedbackNote, setFeedbackNote] = useState<string | null>(null);
  const [clarificationAnswer, setClarificationAnswer] = useState("");

  const intent = result?.extractedIntent ?? null;

  async function onGenerate(event: FormEvent) {
    event.preventDefault();
    setLoading(true);
    setError(null);
    setClarification(null);
    setResult(null);
    setFeedbackNote(null);
    try {
      const generated = await generatePlaylist(prompt.trim());
      setResult(generated);
      setHistory(pushGenerationHistory({
        prompt: prompt.trim(),
        timestamp: new Date().toISOString(),
        status: "success",
        playlistTitle: generated.playlistName
      }));
    } catch (err) {
      const message = err instanceof Error ? err.message : "Playlist generation failed.";
      const question = clarificationQuestion(
        message,
        err instanceof ApiError ? err.fieldErrors : []
      );
      if (question) {
        setClarification(question);
        setHistory(pushGenerationHistory({
          prompt: prompt.trim(),
          timestamp: new Date().toISOString(),
          status: "clarification"
        }));
      } else {
        setError(message);
        setHistory(pushGenerationHistory({
          prompt: prompt.trim(),
          timestamp: new Date().toISOString(),
          status: "error"
        }));
      }
      if (err instanceof ApiError && err.status === 401) {
        setError("Your session expired. Sign in with Spotify again.");
      }
    } finally {
      setLoading(false);
    }
  }

  async function onFeedback(event: FormEvent) {
    event.preventDefault();
    setFeedbackNote(null);
    try {
      const response = await submitFeedback({
        satisfied,
        comment: comment.trim() || undefined,
        rememberThis: rememberThis.trim() || undefined
      });
      setFeedbackNote(
        response.suggestion
          ? `Feedback counted. A pending suggestion was created (${response.suggestion.confirmationStatus}). Confirm it on My Preferences.`
          : "Feedback counted. The general comment was accepted and discarded by the backend; it was not stored."
      );
      setComment("");
      setRememberThis("");
    } catch (err) {
      setFeedbackNote(err instanceof Error ? err.message : "Feedback could not be submitted.");
    }
  }

  return (
    <div>
      <h1 className="page-title">Playlist Generator</h1>
      <p className="muted">Describe a playlist in natural language. The console shows the backend result; it does not judge quality for you.</p>
      <div className="banner info">
        Stored preferences are not used during playlist generation. Preference memory is a separate subsystem.
      </div>

      <form className="card" onSubmit={onGenerate}>
        <label htmlFor="prompt">Natural-language request</label>
        <textarea id="prompt" value={prompt} onChange={(event) => setPrompt(event.target.value)} minLength={10} maxLength={2000} />
        <div className="chips">
          {EXAMPLES.map((example) => (
            <button key={example} type="button" className="chip" onClick={() => setPrompt(example)}>{example}</button>
          ))}
        </div>
        <div className="row" style={{ marginTop: "0.9rem" }}>
          <button className="btn" type="submit" disabled={loading || prompt.trim().length < 10}>
            {loading ? "Generating…" : "Generate Playlist"}
          </button>
          {loading && <span className="muted">Extracting intent, searching Spotify, and creating the playlist…</span>}
        </div>
      </form>

      {clarification && (
        <div className="banner warn">
          <strong>Clarification needed.</strong> {clarification}
          <p className="muted">The backend currently returns clarification as a validation error. There is no conversational continuation API, so edit the prompt with the missing detail and generate again.</p>
          <label htmlFor="clarification-answer">Add the missing detail to the prompt</label>
          <div className="row">
            <input
              id="clarification-answer"
              className="grow"
              value={clarificationAnswer}
              onChange={(event) => setClarificationAnswer(event.target.value)}
              placeholder="For example: my favorite band is Radiohead"
            />
            <button
              type="button"
              className="btn secondary"
              onClick={() => {
                if (clarificationAnswer.trim()) {
                  setPrompt(`${prompt.trim()} ${clarificationAnswer.trim()}`);
                  setClarification(null);
                  setClarificationAnswer("");
                }
              }}
            >
              Add to prompt
            </button>
          </div>
        </div>
      )}
      {error && <div className="banner error">{error}</div>}

      {result && (
        <>
          <section className="card">
            <h2>{result.playlistName}</h2>
            <p className="muted">{result.trackCount} track(s) · status {result.status}</p>
            {result.playlistUrl && <p><a href={result.playlistUrl} target="_blank" rel="noreferrer">Open playlist in Spotify</a></p>}
            {result.requestedTrackCount != null && result.trackCount < result.requestedTrackCount && (
              <div className="banner warn">Requested {result.requestedTrackCount} tracks; the backend returned {result.trackCount}.</div>
            )}
            <table>
              <thead>
                <tr><th>#</th><th>Track</th><th>Artist</th><th>Album</th><th>Duration</th></tr>
              </thead>
              <tbody>
                {result.tracks.map((track, index) => {
                  const href = spotifyTrackUrl(track.id);
                  return (
                    <tr key={`${track.id}-${index}`}>
                      <td>{index + 1}</td>
                      <td>{href ? <a href={href} target="_blank" rel="noreferrer">{track.name}</a> : track.name}</td>
                      <td>{track.artist}</td>
                      <td>{track.album || "—"}</td>
                      <td>{formatDuration(track.durationMs)}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </section>

          <details className="card" open>
            <summary>What the AI understood</summary>
            {intent ? <IntentView intent={intent} fallbackTitle={result.extractedTitle} fallbackArtists={result.extractedArtists} /> : (
              <p>The API returned title <strong>{result.extractedTitle || "—"}</strong>, artists {listOrDash(result.extractedArtists)}, requested tracks {result.requestedTrackCount ?? "—"}.</p>
            )}
          </details>

          <details className="card">
            <summary>Spotify searches actually performed</summary>
            {result.searchDiagnostics?.length ? result.searchDiagnostics.map((diag, index) => (
              <div key={index} style={{ marginTop: "0.8rem" }}>
                <p><strong>Search {index + 1}</strong> · input {diag.inputQuery || "—"} · Spotify q {diag.spotifyQuery || "—"}</p>
                {diag.selected && <p className="muted">Selected: {diag.selected.name} — {diag.selected.artist}</p>}
                <ul>
                  {(diag.candidates || []).map((candidate) => (
                    <li key={candidate.id}>{candidate.name} — {candidate.artist}</li>
                  ))}
                </ul>
              </div>
            )) : <p className="muted">No search diagnostics were returned.</p>}
          </details>

          <section className="card">
            <h3>Constraint verification</h3>
            <p className="muted">
              The API does not return a per-constraint verification report. Use the extracted intent,
              search diagnostics, selected tracks, unsupported criteria, and error messages to judge
              whether hard constraints were actually enforced.
            </p>
          </section>

          <form className="card" onSubmit={onFeedback}>
            <h3>Preference feedback</h3>
            <p className="muted">General comments are validated and discarded. Only <code>rememberThis</code> becomes a pending suggestion.</p>
            <label><input type="checkbox" checked={satisfied} onChange={(event) => setSatisfied(event.target.checked)} /> I was satisfied with this playlist</label>
            <label htmlFor="comment">General comment</label>
            <textarea id="comment" value={comment} onChange={(event) => setComment(event.target.value)} />
            <label htmlFor="remember">Remember this preference</label>
            <input id="remember" value={rememberThis} onChange={(event) => setRememberThis(event.target.value)} maxLength={500} />
            <div className="row" style={{ marginTop: "0.8rem" }}>
              <button className="btn" type="submit">Submit feedback</button>
            </div>
            {feedbackNote && <div className="banner info">{feedbackNote}</div>}
          </form>
        </>
      )}

      <section className="card">
        <h3>Session history</h3>
        {history.length === 0 && <p className="muted">No generations in this browser session yet.</p>}
        {history.map((item) => (
          <button key={item.timestamp + item.prompt} className="chip" style={{ display: "block", marginTop: "0.4rem" }} onClick={() => setPrompt(item.prompt)}>
            {new Date(item.timestamp).toLocaleTimeString()} · {item.status} · {item.playlistTitle || item.prompt}
          </button>
        ))}
      </section>
    </div>
  );
}

function IntentView({
  intent,
  fallbackTitle,
  fallbackArtists
}: {
  intent: ExtractedIntent;
  fallbackTitle: string | null;
  fallbackArtists: string[];
}) {
  const rows = useMemo(() => ([
    ["Title", intent.title || fallbackTitle || "—"],
    ["Description", intent.description || "—"],
    ["Concept", intent.concept || "—"],
    ["Occasion", intent.occasion || "—"],
    ["Genres", listOrDash(intent.genres)],
    ["Moods", listOrDash(intent.moods)],
    ["Artists", listOrDash(intent.artists?.length ? intent.artists : fallbackArtists)],
    ["Required artists", listOrDash(intent.requiredArtists)],
    ["Preferred artists", listOrDash(intent.preferredArtists)],
    ["Excluded artists", listOrDash(intent.excludedArtists)],
    ["Required tracks", listOrDash(intent.requiredTracks)],
    ["Excluded tracks", listOrDash(intent.excludedTracks)],
    ["Inspiration tracks", listOrDash(intent.inspirationTracks)],
    ["Albums", listOrDash(intent.albums)],
    ["Year range", intent.yearStart != null ? `${intent.yearStart}–${intent.yearEnd ?? intent.yearStart}` : "—"],
    ["Duration minutes", intent.durationMinutes ?? "—"],
    ["Duration mode", intent.durationMode || "—"],
    ["Max tracks", String(intent.maxTracks)],
    ["Min tracks", intent.minTracks ?? "—"],
    ["Exact track count", intent.exactTrackCount ? "yes" : "no"],
    ["Energy", intent.energy || "—"],
    ["Energy progression", intent.energyProgression || "—"],
    ["Popularity preference", intent.popularityPreference || "—"],
    ["Avoid explicit", intent.avoidExplicit == null ? "—" : intent.avoidExplicit ? "yes" : "no"],
    ["Instrumental preference", intent.instrumentalPreference || "—"],
    ["Excluded versions", listOrDash(intent.excludedVersions)],
    ["Preferred versions", listOrDash(intent.preferredVersions)],
    ["Languages", listOrDash(intent.languages)],
    ["Max tracks per artist", intent.maxTracksPerArtist ?? "—"],
    ["Min tracks per required artist", intent.minTracksPerRequiredArtist ?? "—"],
    ["Avoid consecutive same artist", intent.avoidConsecutiveSameArtist == null ? "—" : intent.avoidConsecutiveSameArtist ? "yes" : "no"],
    ["Start with", intent.startWith || "—"],
    ["End with", intent.endWith || "—"],
    ["Sequencing notes", intent.sequencingNotes || "—"],
    ["Hard constraints", listOrDash(intent.hardConstraints)],
    ["Soft preferences", listOrDash(intent.softPreferences)],
    ["Inferred notes", listOrDash(intent.inferredNotes)],
    ["Ambiguities", listOrDash(intent.ambiguities)],
    ["Unsupported criteria", listOrDash(intent.unsupportedCriteria)],
    ["Clarification", intent.clarificationNeeded ? intent.clarificationQuestion || "yes" : "no"]
  ]), [intent, fallbackTitle, fallbackArtists]);

  return (
    <div className="intent-grid" style={{ marginTop: "0.8rem" }}>
      {rows.map(([label, value]) => (
        <div key={label}>
          <div className="muted">{label}</div>
          <div>{value}</div>
        </div>
      ))}
    </div>
  );
}
