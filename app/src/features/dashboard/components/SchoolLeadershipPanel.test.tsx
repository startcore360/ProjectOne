import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { clearSharedGet } from "../api/sharedGet";
import api from "../../../services/axios";
import { SchoolLeadershipPanel } from "./SchoolLeadershipPanel";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn() } }));

describe("SchoolLeadershipPanel", () => {
  beforeEach(() => { vi.clearAllMocks(); clearSharedGet(); });

  it("shows the Principal and the Head of Department for the staff member", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: {
      principals: [{ name: "Dr. Rao", institution: "Green Valley School" }],
      heads: [{ name: "Ms. Iyer", department: "Science" }],
    } } as never);
    render(<SchoolLeadershipPanel tenantId="t1" />);
    expect(await screen.findByText("Dr. Rao")).toBeInTheDocument();
    expect(screen.getByText(/Principal · Green Valley School/)).toBeInTheDocument();
    expect(screen.getByText("Ms. Iyer")).toBeInTheDocument();
    expect(screen.getByText(/Head of Department · Science/)).toBeInTheDocument();
    expect(vi.mocked(api.get)).toHaveBeenCalledWith("/api/tenants/t1/portal/teacher/leadership");
  });

  it("shows a friendly empty state when no leadership is assigned", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: { principals: [], heads: [] } } as never);
    render(<SchoolLeadershipPanel tenantId="t1" />);
    expect(await screen.findByText("No leadership listed yet")).toBeInTheDocument();
  });

  it("offers a Retry on failure", async () => {
    vi.mocked(api.get)
      .mockRejectedValueOnce({ response: { status: 503 } })
      .mockResolvedValueOnce({ data: { principals: [{ name: "Dr. Rao", institution: "GV" }], heads: [] } } as never);
    render(<SchoolLeadershipPanel tenantId="t1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
    expect(await screen.findByText("Dr. Rao")).toBeInTheDocument();
  });
});
