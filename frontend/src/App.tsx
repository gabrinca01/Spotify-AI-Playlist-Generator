import { useEffect, useState } from "react";
import { getCurrentUser, logout } from "./api/client";
import { ApiError } from "./api/http";
import type { CurrentUser } from "./api/types";
import { GeneratorPage } from "./pages/GeneratorPage";
import { PreferencesPage } from "./pages/PreferencesPage";
import { RetrievalPage } from "./pages/RetrievalPage";

type Page = "generator" | "preferences" | "retrieval";

export default function App() {
  const [user, setUser] = useState<CurrentUser | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [page, setPage] = useState<Page>("generator");

  useEffect(() => {
    if (location.hostname === "localhost") {
      location.replace(location.href.replace("localhost", "127.0.0.1"));
      return;
    }
    getCurrentUser()
      .then(setUser)
      .catch((err: unknown) => {
        if (!(err instanceof ApiError) || err.status !== 401) {
          setError(err instanceof Error ? err.message : "Could not check the current session.");
        }
      })
      .finally(() => setLoading(false));
  }, []);

  if (loading) {
    return <div className="login muted">Checking Spotify session…</div>;
  }

  if (!user) {
    return (
      <div className="login card">
        <h1>Spotify AI Testing Console</h1>
        <p className="muted">Sign in with Spotify to generate playlists and inspect preferences.</p>
        <p className="muted">Use <strong>http://127.0.0.1:8080</strong> after building the UI, or the Vite proxy on 5173 for UI-only work. Spotify OAuth returns to the backend origin.</p>
        {error && <div className="banner error">{error}</div>}
        <p><a className="btn" href="/oauth2/authorization/spotify">Login with Spotify</a></p>
      </div>
    );
  }

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand">Playlist Console</div>
        <p className="muted">{user.displayName || user.spotifyUserId}</p>
        <button className={`nav-btn ${page === "generator" ? "active" : ""}`} onClick={() => setPage("generator")}>Playlist Generator</button>
        <button className={`nav-btn ${page === "preferences" ? "active" : ""}`} onClick={() => setPage("preferences")}>My Preferences</button>
        <button className={`nav-btn ${page === "retrieval" ? "active" : ""}`} onClick={() => setPage("retrieval")}>Preference Testing</button>
        <button
          className="btn secondary"
          style={{ marginTop: "1rem" }}
          onClick={() => logout().finally(() => location.reload())}
        >
          Log out
        </button>
      </aside>
      <main className="main">
        {page === "generator" && <GeneratorPage />}
        {page === "preferences" && <PreferencesPage />}
        {page === "retrieval" && <RetrievalPage />}
      </main>
    </div>
  );
}
