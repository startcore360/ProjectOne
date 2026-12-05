import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../services/axios";
import { SupportSessionDashboard } from "./SupportSessionDashboard";

vi.mock("../../services/axios", () => ({ default: { get: vi.fn() } }));

const session = {
  token: "t",
  tenantId: "tenant-1",
  expiresAt: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
  ticketNumber: "SUP-1",
};

function renderDashboard(onEnd = vi.fn()) {
  render(
    <MemoryRouter>
      <SupportSessionDashboard session={session} onEndSession={onEnd} />
    </MemoryRouter>,
  );
  return onEnd;
}

describe("SupportSessionDashboard", () => {
  beforeEach(() => vi.clearAllMocks());

  it("shows a retry state when no institution count can be read", async () => {
    vi.mocked(api.get).mockRejectedValue(new Error("boom"));
    renderDashboard();
    expect(await screen.findByText("We could not load the counts")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("asks for confirmation before ending the session", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [] });
    const onEnd = renderDashboard();
    await waitFor(() => expect(screen.queryByText("Classes")).toBeInTheDocument());

    fireEvent.click(screen.getByRole("button", { name: "End support session" }));
    expect(await screen.findByText("End this support session?")).toBeInTheDocument();
    expect(onEnd).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "End session" }));
    await waitFor(() => expect(onEnd).toHaveBeenCalledTimes(1));
  });
});
