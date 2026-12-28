import { describe, expect, it } from "vitest";
import { clarificationQuestion, formatDuration, spotifyTrackUrl } from "./format";

describe("format helpers", () => {
  it("formats duration and Spotify URLs from backend track ids", () => {
    expect(formatDuration(264000)).toBe("4:24");
    expect(spotifyTrackUrl("spotify:track:4uLU6hMCjMI75M1A2tKUQC")).toBe(
      "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"
    );
  });

  it("extracts clarification questions from backend validation messages", () => {
    expect(
      clarificationQuestion("Validation failed for 'clarification': Which band should this playlist follow?")
    ).toBe("Which band should this playlist follow?");
  });
});
