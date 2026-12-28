import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { RetrievalPage } from "./RetrievalPage";
import { mockApi } from "../test/mockApi";

afterEach(() => {
  vi.unstubAllGlobals();
  sessionStorage.clear();
});

describe("RetrievalPage", () => {
  it("shows returned memories and cosine distances", async () => {
    mockApi([
      {
        method: "POST",
        path: "/api/v1/users/me/preferences/memories/search",
        body: {
          results: [
            {
              memoryId: "11111111-1111-1111-1111-111111111111",
              content: "I enjoy alternative rock, especially Radiohead.",
              origin: "ONBOARDING",
              cosineDistance: 0.12
            }
          ]
        }
      }
    ]);
    const user = userEvent.setup();
    render(<RetrievalPage />);
    await user.click(screen.getByRole("button", { name: "Search memories" }));

    expect(await screen.findByText("Outcome: FOUND")).toBeInTheDocument();
    expect(screen.getByText("I enjoy alternative rock, especially Radiohead.")).toBeInTheDocument();
    expect(screen.getByText(/cosine distance 0.12/)).toBeInTheDocument();
  });

  it("shows retrieval unavailable without treating HTTP 200 as a pass", async () => {
    mockApi([
      {
        method: "POST",
        path: "/api/v1/users/me/preferences/memories/search",
        status: 503,
        body: {
          errorCode: "RETRIEVAL_UNAVAILABLE",
          message: "Preference retrieval is not available"
        }
      }
    ]);
    const user = userEvent.setup();
    render(<RetrievalPage />);
    await user.click(screen.getByRole("button", { name: "Search memories" }));

    expect(await screen.findByText("Outcome: RETRIEVAL_UNAVAILABLE")).toBeInTheDocument();
    expect(screen.getByText(/Preference retrieval is unavailable/)).toBeInTheDocument();
  });
});
