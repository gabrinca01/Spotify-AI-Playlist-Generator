import { FormEvent, useState } from "react";
import { searchMemories } from "../api/client";
import { ApiError } from "../api/http";
import type { MemorySearchResult } from "../api/types";
import { loadRetrievalHistory, pushRetrievalHistory, type RetrievalHistoryItem } from "../lib/history";

const EXAMPLES = [
  "Suggest something similar to Radiohead.",
  "I want music that is not too mainstream.",
  "Create something with a melancholic atmosphere.",
  "I want some upbeat commercial dance music."
];

export function RetrievalPage() {
  const [query, setQuery] = useState(EXAMPLES[0]);
  const [limit, setLimit] = useState(5);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [outcome, setOutcome] = useState<string | null>(null);
  const [results, setResults] = useState<MemorySearchResult[] | null>(null);
  const [history, setHistory] = useState<RetrievalHistoryItem[]>(() => loadRetrievalHistory());

  async function onSearch(event: FormEvent) {
    event.preventDefault();
    setLoading(true);
    setError(null);
    setOutcome(null);
    setResults(null);
    try {
      const response = await searchMemories(query.trim(), limit);
      const nextOutcome = response.results.length ? "FOUND" : "NO_RELEVANT_PREFERENCES";
      setResults(response.results);
      setOutcome(nextOutcome);
      setHistory(pushRetrievalHistory({
        query: query.trim(),
        timestamp: new Date().toISOString(),
        outcome: nextOutcome
      }));
    } catch (err) {
      const unavailable = err instanceof ApiError && (err.status === 503 || err.errorCode === "RETRIEVAL_UNAVAILABLE");
      const message = unavailable
        ? "Preference retrieval is unavailable. Enable retrieval and indexing, then try again."
        : err instanceof Error ? err.message : "Search failed.";
      setError(message);
      setOutcome(unavailable ? "RETRIEVAL_UNAVAILABLE" : "ERROR");
      setHistory(pushRetrievalHistory({
        query: query.trim(),
        timestamp: new Date().toISOString(),
        outcome: unavailable ? "RETRIEVAL_UNAVAILABLE" : "ERROR"
      }));
    } finally {
      setLoading(false);
    }
  }

  return (
    <div>
      <h1 className="page-title">Preference Testing</h1>
      <p className="muted">Run a semantic search over confirmed, indexed memories. Scores are shown only when the API returns them. HTTP 200 is not treated as a quality pass.</p>
      <form className="card" onSubmit={onSearch}>
        <label htmlFor="query">Query</label>
        <textarea id="query" value={query} onChange={(event) => setQuery(event.target.value)} maxLength={500} />
        <label htmlFor="limit">Limit (1–10)</label>
        <input id="limit" type="number" min={1} max={10} value={limit} onChange={(event) => setLimit(Number(event.target.value))} />
        <div className="chips">
          {EXAMPLES.map((example) => (
            <button key={example} type="button" className="chip" onClick={() => setQuery(example)}>{example}</button>
          ))}
        </div>
        <div className="row" style={{ marginTop: "0.8rem" }}>
          <button className="btn" type="submit" disabled={loading || !query.trim()}>{loading ? "Searching…" : "Search memories"}</button>
        </div>
      </form>

      {outcome && <div className={`banner ${outcome === "RETRIEVAL_UNAVAILABLE" || outcome === "ERROR" ? "error" : "info"}`}>Outcome: {outcome}</div>}
      {error && <div className="banner error">{error}</div>}
      {results && (
        <section className="card">
          <h2>Returned memories</h2>
          {results.length === 0 && <p className="muted">The API returned no memories for this query.</p>}
          {results.map((result) => (
            <div key={result.memoryId} className="card">
              <p>{result.content}</p>
              <p className="muted">{result.origin} · cosine distance {result.cosineDistance}</p>
            </div>
          ))}
        </section>
      )}

      <section className="card">
        <h3>Recent queries</h3>
        {history.length === 0 && <p className="muted">No retrieval queries in this session yet.</p>}
        {history.map((item) => (
          <button key={item.timestamp + item.query} className="chip" style={{ display: "block", marginTop: "0.4rem" }} onClick={() => setQuery(item.query)}>
            {new Date(item.timestamp).toLocaleTimeString()} · {item.outcome} · {item.query}
          </button>
        ))}
      </section>
    </div>
  );
}
