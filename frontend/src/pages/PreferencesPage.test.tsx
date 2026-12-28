import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { PreferencesPage } from "./PreferencesPage";
import { mockApi } from "../test/mockApi";

const preferences = {
  profile: {
    preferredGenres: ["alternative rock"],
    preferredDecades: [1990],
    preferredMoods: ["melancholic"],
    energy: "MEDIUM",
    instrumental: "NEUTRAL",
    explicitContent: "ALLOW",
    updatedAt: "2026-12-21T10:00:00Z"
  },
  memories: [
    {
      id: "11111111-1111-1111-1111-111111111111",
      content: "I enjoy alternative rock, especially Radiohead.",
      origin: "ONBOARDING",
      confirmationStatus: "CONFIRMED",
      indexingStatus: "INDEXED",
      createdAt: "2026-12-21T10:00:00Z",
      updatedAt: "2026-12-21T10:05:00Z"
    }
  ],
  pendingSuggestionCount: 1
};

const suggestions = [
  {
    id: "22222222-2222-2222-2222-222222222222",
    content: "I prefer original studio versions over live recordings.",
    origin: "EXPLICIT_FEEDBACK",
    confirmationStatus: "PENDING",
    createdAt: "2026-12-21T11:00:00Z",
    confirmedAt: null
  }
];

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("PreferencesPage", () => {
  it("loads the structured profile and confirmed memories", async () => {
    mockApi([
      { path: "/api/v1/users/me/preferences", body: preferences },
      { path: "/api/v1/users/me/preferences/suggestions", body: suggestions }
    ]);
    render(<PreferencesPage />);

    expect(await screen.findByDisplayValue("alternative rock")).toBeInTheDocument();
    expect(screen.getByText("I enjoy alternative rock, especially Radiohead.")).toBeInTheDocument();
    expect(screen.getByText("INDEXED")).toBeInTheDocument();
    expect(screen.getByText("I prefer original studio versions over live recordings.")).toBeInTheDocument();
  });

  it("saves structured preferences through the profile endpoint", async () => {
    const fetchMock = mockApi([
      { path: "/api/v1/users/me/preferences", body: preferences },
      { path: "/api/v1/users/me/preferences/suggestions", body: suggestions },
      { method: "PUT", path: "/api/v1/users/me/preferences/profile", body: preferences }
    ]);
    const user = userEvent.setup();
    render(<PreferencesPage />);
    await screen.findByDisplayValue("alternative rock");

    await user.clear(screen.getByPlaceholderText("alternative rock, indie rock"));
    await user.type(screen.getByPlaceholderText("alternative rock, indie rock"), "indie rock");
    await user.click(screen.getByRole("button", { name: "Save profile" }));

    await waitFor(() => {
      expect(fetchMock.mock.calls.some((call) => String(call[0]).includes("/preferences/profile"))).toBe(true);
    });
    const saveCall = fetchMock.mock.calls.find((call) => String(call[0]).includes("/preferences/profile"));
    expect(JSON.parse(String(saveCall?.[1]?.body))).toMatchObject({
      preferredGenres: ["indie rock"],
      preferredDecades: [1990]
    });
    expect(await screen.findByText("Structured preferences saved.")).toBeInTheDocument();
  });

  it("confirms and rejects pending suggestions", async () => {
    const fetchMock = mockApi([
      { path: "/api/v1/users/me/preferences", body: preferences },
      { path: "/api/v1/users/me/preferences/suggestions", body: suggestions },
      {
        method: "POST",
        path: "/api/v1/users/me/preferences/suggestions/22222222-2222-2222-2222-222222222222/confirm",
        body: { ...suggestions[0], confirmationStatus: "CONFIRMED" }
      },
      {
        method: "POST",
        path: "/api/v1/users/me/preferences/suggestions/22222222-2222-2222-2222-222222222222/reject",
        status: 204
      }
    ]);
    const user = userEvent.setup();
    render(<PreferencesPage />);
    await screen.findByText("I prefer original studio versions over live recordings.");

    await user.click(screen.getByRole("button", { name: "Confirm" }));
    await waitFor(() => {
      expect(fetchMock.mock.calls.some((call) => String(call[0]).includes("/confirm"))).toBe(true);
    });

    await user.click(screen.getByRole("button", { name: "Reject" }));
    await waitFor(() => {
      expect(fetchMock.mock.calls.some((call) => String(call[0]).includes("/reject"))).toBe(true);
    });
  });
});
