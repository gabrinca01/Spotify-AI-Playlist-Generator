import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { GeneratorPage } from "./GeneratorPage";
import { mockApi, samplePlaylist } from "../test/mockApi";

afterEach(() => {
  vi.unstubAllGlobals();
  sessionStorage.clear();
});

describe("GeneratorPage", () => {
  it("renders generated tracks and extracted intent after a successful generation", async () => {
    mockApi([
      { method: "POST", path: "/api/v1/playlists/generate", status: 201, body: samplePlaylist }
    ]);
    const user = userEvent.setup();
    render(<GeneratorPage />);

    await user.click(screen.getByRole("button", { name: "Generate Playlist" }));

    expect(await screen.findByRole("heading", { name: "90s Alternative Rock" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open playlist in Spotify" })).toHaveAttribute(
      "href",
      "https://open.spotify.com/playlist/pl1"
    );
    expect(screen.getByRole("link", { name: "Karma Police" })).toHaveAttribute(
      "href",
      "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"
    );
    expect(screen.getAllByText("Radiohead").length).toBeGreaterThan(0);
    expect(screen.getAllByText("OK Computer").length).toBeGreaterThan(0);
    expect(screen.getByText("alternative rock")).toBeInTheDocument();
    expect(screen.getByText("Required artists")).toBeInTheDocument();
    expect(screen.getByText("genre: alternative rock, years: 1990-1999")).toBeInTheDocument();
    expect(screen.getByText(/audio features/)).toBeInTheDocument();
    expect(screen.getByText(/does not return a per-constraint verification report/)).toBeInTheDocument();
  });

  it("shows a readable error when generation fails", async () => {
    mockApi([
      {
        method: "POST",
        path: "/api/v1/playlists/generate",
        status: 502,
        body: { errorCode: "AI_SERVICE_ERROR", message: "The language model is unavailable." }
      }
    ]);
    const user = userEvent.setup();
    render(<GeneratorPage />);

    await user.click(screen.getByRole("button", { name: "Generate Playlist" }));

    expect(await screen.findByText("The language model is unavailable.")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "90s Alternative Rock" })).not.toBeInTheDocument();
  });

  it("shows clarification as a prompt edit, not a fake conversation", async () => {
    mockApi([
      {
        method: "POST",
        path: "/api/v1/playlists/generate",
        status: 400,
        body: {
          errorCode: "VALIDATION_ERROR",
          message: "Validation failed for 'clarification': Which band should this playlist follow?"
        }
      }
    ]);
    const user = userEvent.setup();
    render(<GeneratorPage />);
    await user.clear(screen.getByLabelText("Natural-language request"));
    await user.type(screen.getByLabelText("Natural-language request"), "Create something like my favorite band.");
    await user.click(screen.getByRole("button", { name: "Generate Playlist" }));

    expect(await screen.findByText(/Which band should this playlist follow/)).toBeInTheDocument();
    expect(screen.getByText(/no conversational continuation API/)).toBeInTheDocument();
  });
});
