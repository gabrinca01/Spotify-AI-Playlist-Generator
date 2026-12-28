import { FormEvent, useEffect, useState } from "react";
import {
  confirmSuggestion,
  deleteAllPreferences,
  getPreferences,
  listSuggestions,
  reindexMemory,
  rejectSuggestion,
  savePreferenceProfile
} from "../api/client";
import type { PreferenceSuggestion, UserPreferences } from "../api/types";

function splitList(value: string): string[] {
  return value.split(",").map((item) => item.trim()).filter(Boolean);
}

export function PreferencesPage() {
  const [data, setData] = useState<UserPreferences | null>(null);
  const [suggestions, setSuggestions] = useState<PreferenceSuggestion[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [genres, setGenres] = useState("");
  const [decades, setDecades] = useState("");
  const [moods, setMoods] = useState("");
  const [energy, setEnergy] = useState("");
  const [instrumental, setInstrumental] = useState("");
  const [explicitContent, setExplicitContent] = useState("");
  const [freeText, setFreeText] = useState("");

  async function refresh() {
    setLoading(true);
    setError(null);
    try {
      const [preferences, pending] = await Promise.all([getPreferences(), listSuggestions()]);
      setData(preferences);
      setSuggestions(pending);
      setGenres((preferences.profile?.preferredGenres || []).join(", "));
      setDecades((preferences.profile?.preferredDecades || []).join(", "));
      setMoods((preferences.profile?.preferredMoods || []).join(", "));
      setEnergy(preferences.profile?.energy || "");
      setInstrumental(preferences.profile?.instrumental || "");
      setExplicitContent(preferences.profile?.explicitContent || "");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not load preferences.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void refresh();
  }, []);

  async function onSave(event: FormEvent) {
    event.preventDefault();
    setNote(null);
    try {
      const parsedDecades = splitList(decades).map(Number);
      if (parsedDecades.some((value) => !Number.isInteger(value))) {
        setError("Preferred decades must be whole years such as 1990 or 2000.");
        return;
      }
      const saved = await savePreferenceProfile({
        preferredGenres: splitList(genres),
        preferredDecades: parsedDecades,
        preferredMoods: splitList(moods),
        energy: energy || null,
        instrumental: instrumental || null,
        explicitContent: explicitContent || null,
        freeTextPreferences: freeText.trim() ? [freeText.trim()] : []
      });
      setData(saved);
      setFreeText("");
      setNote("Structured preferences saved.");
      await refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save preferences.");
    }
  }

  async function onDelete() {
    if (!window.confirm("Delete the structured profile and every stored preference?")) {
      return;
    }
    try {
      await deleteAllPreferences();
      setNote("All preferences deleted.");
      await refresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not delete preferences.");
    }
  }

  return (
    <div>
      <h1 className="page-title">My Preferences</h1>
      <p className="muted">Inspect and edit stored preferences. These values are not applied automatically during playlist generation.</p>
      {loading && <p className="muted">Loading preferences…</p>}
      {error && <div className="banner error">{error}</div>}
      {note && <div className="banner ok">{note}</div>}

      <form className="card" onSubmit={onSave}>
        <h2>Structured preferences</h2>
        {!data?.profile && <p className="muted">No structured profile has been saved yet.</p>}
        <div className="grid-2">
          <div><label>Preferred genres</label><input value={genres} onChange={(e) => setGenres(e.target.value)} placeholder="alternative rock, indie rock" /></div>
          <div><label>Preferred decades</label><input value={decades} onChange={(e) => setDecades(e.target.value)} placeholder="1990, 2000" /></div>
          <div><label>Preferred moods</label><input value={moods} onChange={(e) => setMoods(e.target.value)} /></div>
          <div>
            <label>Energy</label>
            <select value={energy} onChange={(e) => setEnergy(e.target.value)}>
              <option value="">Unspecified</option>
              <option value="LOW">LOW</option>
              <option value="MEDIUM">MEDIUM</option>
              <option value="HIGH">HIGH</option>
            </select>
          </div>
          <div>
            <label>Instrumental</label>
            <select value={instrumental} onChange={(e) => setInstrumental(e.target.value)}>
              <option value="">Unspecified</option>
              <option value="PREFER">PREFER</option>
              <option value="NEUTRAL">NEUTRAL</option>
              <option value="AVOID">AVOID</option>
            </select>
          </div>
          <div>
            <label>Explicit content</label>
            <select value={explicitContent} onChange={(e) => setExplicitContent(e.target.value)}>
              <option value="">Unspecified</option>
              <option value="ALLOW">ALLOW</option>
              <option value="AVOID">AVOID</option>
            </select>
          </div>
        </div>
        <label htmlFor="free-text" style={{ marginTop: "0.8rem" }}>Add a free-text preference</label>
        <input id="free-text" value={freeText} onChange={(e) => setFreeText(e.target.value)} maxLength={500} />
        <div className="row" style={{ marginTop: "0.8rem" }}>
          <button className="btn" type="submit">Save profile</button>
          <button className="btn danger" type="button" onClick={() => void onDelete()}>Delete all preferences</button>
        </div>
      </form>

      <section className="card">
        <h2>Confirmed memories</h2>
        {!data?.memories.length && <p className="muted">No confirmed memories yet.</p>}
        {data?.memories.map((memory) => (
          <div key={memory.id} className="card">
            <p>{memory.content}</p>
            <p className="muted">
              {memory.origin} · created {new Date(memory.createdAt).toLocaleString()}
              {memory.updatedAt ? ` · updated ${new Date(memory.updatedAt).toLocaleString()}` : ""}
            </p>
            <span className={`badge ${memory.indexingStatus}`}>{memory.indexingStatus}</span>
            <button className="btn secondary" style={{ marginLeft: "0.6rem" }} onClick={() => reindexMemory(memory.id).then(() => refresh()).catch((err) => setError(err.message))}>
              Reindex
            </button>
          </div>
        ))}
      </section>

      <section className="card">
        <h2>Pending suggestions</h2>
        <p className="muted">{data?.pendingSuggestionCount ?? 0} pending. Suggestions are never confirmed automatically.</p>
        {suggestions.length === 0 && <p className="muted">No pending suggestions.</p>}
        {suggestions.map((suggestion) => (
          <div key={suggestion.id} className="card">
            <p>{suggestion.content}</p>
            <p className="muted">{suggestion.confirmationStatus} · {suggestion.origin}</p>
            <div className="row">
              <button className="btn" onClick={() => confirmSuggestion(suggestion.id).then(() => refresh()).catch((err) => setError(err.message))}>Confirm</button>
              <button className="btn secondary" onClick={() => rejectSuggestion(suggestion.id).then(() => refresh()).catch((err) => setError(err.message))}>Reject</button>
            </div>
          </div>
        ))}
      </section>
    </div>
  );
}
