import { vi } from "vitest";

export type MockRoute = {
  method?: string;
  path: string | RegExp;
  status?: number;
  body?: unknown;
};

function matches(path: string, expected: string | RegExp): boolean {
  return typeof expected === "string" ? path === expected : expected.test(path);
}

export function mockApi(routes: MockRoute[]) {
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    const path = url.replace(/^https?:\/\/[^/]+/, "");
    const method = (init?.method ?? "GET").toUpperCase();

    if (path === "/api/v1/csrf") {
      return jsonResponse(200, {
        headerName: "X-XSRF-TOKEN",
        parameterName: "_csrf",
        token: "test-csrf-token"
      });
    }

    const route = routes.find((item) => matches(path, item.path) && (item.method ?? "GET") === method);
    if (!route) {
      return jsonResponse(404, { message: `No mock for ${method} ${path}` });
    }
    if (route.status === 204) {
      return new Response(null, { status: 204 });
    }
    return jsonResponse(route.status ?? 200, route.body ?? {});
  });

  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" }
  });
}

export const sampleIntent = {
  schemaVersion: 2,
  title: "90s Alternative Rock",
  description: "Guitar-driven alternative rock",
  concept: "90s alternative",
  occasion: null,
  genres: ["alternative rock"],
  moods: ["energetic"],
  artists: ["Radiohead"],
  requiredArtists: ["Radiohead"],
  preferredArtists: ["Pixies"],
  excludedArtists: ["Nickelback"],
  requiredTracks: [],
  excludedTracks: [],
  inspirationTracks: [],
  albums: [],
  yearStart: 1990,
  yearEnd: 1999,
  durationMinutes: null,
  durationMode: null,
  maxTracks: 20,
  minTracks: null,
  exactTrackCount: false,
  maxTrackDurationMinutes: null,
  energy: "HIGH",
  energyProgression: null,
  popularityPreference: "MAINSTREAM_OK",
  avoidExplicit: null,
  instrumentalPreference: null,
  excludedVersions: [],
  preferredVersions: [],
  languages: [],
  maxTracksPerArtist: null,
  minTracksPerRequiredArtist: 3,
  avoidConsecutiveSameArtist: true,
  startWith: null,
  endWith: null,
  sequencingNotes: null,
  hardConstraints: ["genre: alternative rock", "years: 1990-1999"],
  softPreferences: ["prefer Radiohead"],
  inferredNotes: [],
  ambiguities: [],
  unsupportedCriteria: ["audio features"],
  clarificationNeeded: false,
  clarificationQuestion: null
};

export const samplePlaylist = {
  requestId: "req-1",
  playlistId: "pl1",
  playlistName: "90s Alternative Rock",
  playlistUrl: "https://open.spotify.com/playlist/pl1",
  trackCount: 1,
  status: "COMPLETED",
  tracks: [
    {
      id: "spotify:track:4uLU6hMCjMI75M1A2tKUQC",
      name: "Karma Police",
      artist: "Radiohead",
      album: "OK Computer",
      durationMs: 264000
    }
  ],
  searchDiagnostics: [
    {
      inputQuery: "90s alternative rock",
      spotifyQuery: "genre:alternative rock year:1990-1999",
      candidates: [
        {
          id: "spotify:track:4uLU6hMCjMI75M1A2tKUQC",
          name: "Karma Police",
          artist: "Radiohead",
          album: "OK Computer",
          durationMs: 264000
        }
      ],
      selected: {
        id: "spotify:track:4uLU6hMCjMI75M1A2tKUQC",
        name: "Karma Police",
        artist: "Radiohead",
        album: "OK Computer",
        durationMs: 264000
      }
    }
  ],
  extractedTitle: "90s Alternative Rock",
  extractedArtists: ["Radiohead"],
  requestedTrackCount: 20,
  extractedIntent: sampleIntent,
  completedAt: "2026-12-21T18:00:00Z"
};
