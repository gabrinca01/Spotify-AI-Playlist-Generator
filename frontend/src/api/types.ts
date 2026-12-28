export type CurrentUser = {
  id: string;
  spotifyUserId: string;
  displayName: string | null;
  email: string | null;
  country: string | null;
  profileImageUrl: string | null;
};

export type Track = {
  id: string;
  name: string;
  artist: string;
  album: string | null;
  durationMs: number;
};

export type SearchDiagnostic = {
  inputQuery: string | null;
  spotifyQuery: string | null;
  candidates: Track[];
  selected: Track | null;
};

export type ExtractedIntent = {
  schemaVersion: number;
  title: string | null;
  description: string | null;
  concept: string | null;
  occasion: string | null;
  genres: string[];
  moods: string[];
  artists: string[];
  requiredArtists: string[];
  preferredArtists: string[];
  excludedArtists: string[];
  requiredTracks: string[];
  excludedTracks: string[];
  inspirationTracks: string[];
  albums: string[];
  yearStart: number | null;
  yearEnd: number | null;
  durationMinutes: number | null;
  durationMode: string | null;
  maxTracks: number;
  minTracks: number | null;
  exactTrackCount: boolean;
  maxTrackDurationMinutes: number | null;
  energy: string | null;
  energyProgression: string | null;
  popularityPreference: string | null;
  avoidExplicit: boolean | null;
  instrumentalPreference: string | null;
  excludedVersions: string[];
  preferredVersions: string[];
  languages: string[];
  maxTracksPerArtist: number | null;
  minTracksPerRequiredArtist: number | null;
  avoidConsecutiveSameArtist: boolean | null;
  startWith: string | null;
  endWith: string | null;
  sequencingNotes: string | null;
  hardConstraints: string[];
  softPreferences: string[];
  inferredNotes: string[];
  ambiguities: string[];
  unsupportedCriteria: string[];
  clarificationNeeded: boolean;
  clarificationQuestion: string | null;
};

export type PlaylistGenerationResponse = {
  requestId: string | null;
  playlistId: string;
  playlistName: string;
  playlistUrl: string | null;
  trackCount: number;
  status: string;
  tracks: Track[];
  searchDiagnostics: SearchDiagnostic[];
  extractedTitle: string | null;
  extractedArtists: string[];
  requestedTrackCount: number | null;
  extractedIntent: ExtractedIntent | null;
  completedAt: string | null;
};

export type PreferenceProfile = {
  preferredGenres: string[];
  preferredDecades: number[];
  preferredMoods: string[];
  energy: string | null;
  instrumental: string | null;
  explicitContent: string | null;
  updatedAt: string | null;
};

export type PreferenceMemory = {
  id: string;
  content: string;
  origin: string;
  confirmationStatus: string;
  indexingStatus: string;
  createdAt: string;
  updatedAt: string | null;
};

export type UserPreferences = {
  profile: PreferenceProfile | null;
  memories: PreferenceMemory[];
  pendingSuggestionCount: number;
};

export type PreferenceSuggestion = {
  id: string;
  content: string;
  origin: string;
  confirmationStatus: string;
  createdAt: string;
  confirmedAt: string | null;
};

export type FeedbackResponse = {
  feedbackRecorded: boolean;
  suggestion: { id: string; confirmationStatus: string } | null;
};

export type MemorySearchResult = {
  memoryId: string;
  content: string;
  origin: string;
  cosineDistance: number;
};

export type MemorySearchResponse = {
  results: MemorySearchResult[];
};

export type ApiErrorBody = {
  timestamp?: string;
  status?: number;
  error?: string;
  errorCode?: string;
  message?: string;
  correlationId?: string;
  fieldErrors?: { field: string; message: string }[];
};
