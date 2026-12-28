import { apiBaseUrl, apiRequest, csrfHeaders } from "./http";
import type {
  CurrentUser,
  FeedbackResponse,
  MemorySearchResponse,
  PlaylistGenerationResponse,
  PreferenceSuggestion,
  UserPreferences
} from "./types";

export function getCurrentUser(): Promise<CurrentUser> {
  return apiRequest<CurrentUser>("/api/v1/users/me");
}

export function generatePlaylist(prompt: string): Promise<PlaylistGenerationResponse> {
  return apiRequest<PlaylistGenerationResponse>("/api/v1/playlists/generate", {
    method: "POST",
    body: JSON.stringify({ prompt })
  });
}

export function getPreferences(): Promise<UserPreferences> {
  return apiRequest<UserPreferences>("/api/v1/users/me/preferences");
}

export function savePreferenceProfile(body: Record<string, unknown>): Promise<UserPreferences> {
  return apiRequest<UserPreferences>("/api/v1/users/me/preferences/profile", {
    method: "PUT",
    body: JSON.stringify(body)
  });
}

export function deleteAllPreferences(): Promise<void> {
  return apiRequest<void>("/api/v1/users/me/preferences", { method: "DELETE" });
}

export function submitFeedback(body: {
  satisfied: boolean;
  comment?: string;
  rememberThis?: string;
}): Promise<FeedbackResponse> {
  return apiRequest<FeedbackResponse>("/api/v1/users/me/preferences/feedback", {
    method: "POST",
    body: JSON.stringify(body)
  });
}

export function listSuggestions(): Promise<PreferenceSuggestion[]> {
  return apiRequest<PreferenceSuggestion[]>("/api/v1/users/me/preferences/suggestions");
}

export function confirmSuggestion(id: string): Promise<PreferenceSuggestion> {
  return apiRequest<PreferenceSuggestion>(`/api/v1/users/me/preferences/suggestions/${id}/confirm`, {
    method: "POST"
  });
}

export function rejectSuggestion(id: string): Promise<void> {
  return apiRequest<void>(`/api/v1/users/me/preferences/suggestions/${id}/reject`, {
    method: "POST"
  });
}

export function reindexMemory(id: string): Promise<void> {
  return apiRequest<void>(`/api/v1/users/me/preferences/memories/${id}/reindex`, {
    method: "POST"
  });
}

export function searchMemories(query: string, limit?: number): Promise<MemorySearchResponse> {
  return apiRequest<MemorySearchResponse>("/api/v1/users/me/preferences/memories/search", {
    method: "POST",
    body: JSON.stringify(limit ? { query, limit } : { query })
  });
}

export async function logout(): Promise<void> {
  const csrf = await csrfHeaders();
  await fetch(`${apiBaseUrl()}/logout`, {
    method: "POST",
    headers: csrf,
    credentials: "include",
    redirect: "manual"
  });
}
