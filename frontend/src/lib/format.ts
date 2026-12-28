export function formatDuration(durationMs: number): string {
  const totalSeconds = Math.max(0, Math.round(durationMs / 1000));
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${minutes}:${seconds.toString().padStart(2, "0")}`;
}

export function spotifyTrackUrl(id: string | null | undefined): string | null {
  if (!id) {
    return null;
  }
  const trackId = id.startsWith("spotify:track:") ? id.slice("spotify:track:".length) : id;
  if (!/^[A-Za-z0-9]+$/.test(trackId)) {
    return null;
  }
  return `https://open.spotify.com/track/${trackId}`;
}

export function listOrDash(values: string[] | null | undefined): string {
  return values && values.length ? values.join(", ") : "—";
}

export function clarificationQuestion(
  message: string,
  fieldErrors: { field: string; message: string }[] = []
): string | null {
  const field = fieldErrors.find((item) => item.field === "clarification");
  if (field?.message) {
    return field.message;
  }
  const marker = "Validation failed for 'clarification':";
  if (message.includes(marker)) {
    return message.slice(message.indexOf(marker) + marker.length).trim();
  }
  if (message.toLowerCase().includes("clarification")) {
    return message;
  }
  return null;
}
