import { render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../../services/axios";
import { StepInHistoryPanel } from "./StepInHistoryPanel";

vi.mock("../../../../services/axios", () => ({ default: { get: vi.fn() } }));

describe("StepInHistoryPanel", () => {
  beforeEach(() => vi.clearAllMocks());

  it("lists who stepped in, the work and the reason", async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: [
        {
          who: "Asha Rao",
          area: "Fees and collection",
          reason: "Accountant on leave",
          startedAt: "2026-12-03T10:00:00Z",
          expiresAt: "2026-12-03T10:29:00Z",
        },
      ],
    });
    render(<StepInHistoryPanel tenantId="t1" />);
    expect(await screen.findByText("Asha Rao")).toBeInTheDocument();
    expect(screen.getByText("Fees and collection")).toBeInTheDocument();
    expect(screen.getByText("Accountant on leave")).toBeInTheDocument();
    expect(api.get).toHaveBeenCalledWith("/tenants/t1/handovers/step-ins");
  });

  it("says so when nobody has stepped in", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [] });
    render(<StepInHistoryPanel tenantId="t1" />);
    expect(await screen.findByText("Nobody has stepped in yet.")).toBeInTheDocument();
  });

  it("shows nothing for anyone who is not the owner (403)", async () => {
    vi.mocked(api.get).mockRejectedValue({ response: { status: 403 } });
    const { container } = render(<StepInHistoryPanel tenantId="t1" />);
    await waitFor(() => expect(container).toBeEmptyDOMElement());
  });
});
