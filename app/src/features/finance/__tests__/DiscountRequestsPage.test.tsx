import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import DiscountRequestsPage from "../pages/DiscountRequestsPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), actions: [] as string[] }));

vi.mock("../../../services/axios", () => ({ default: { get: mocks.get } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (pick: (state: unknown) => unknown) => pick({
    auth: { user: { tenantId: "t1", userType: "STAFF" } },
    tenantPermissions: { current: { institutionId: "school-1", allowedActions: mocks.actions } },
  }),
}));

const row = { concessionId: "c1", requestedAt: "2026-12-20T10:00:00Z", amount: 0.01, reason: "Brother studies here", status: "REQUESTED",
  studentFeeAccountId: "a1", studentName: "Asha Rao", studentCode: "S-1", installmentNumber: 2, installmentStatus: "UNPAID",
  feeItemName: "Tuition", requestedByName: "Meena", waitingFor: "Management" };
const show = () => render(<MemoryRouter><DiscountRequestsPage /></MemoryRouter>);

describe("DiscountRequestsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.actions = ["CONCESSION_REQUEST", "LEDGER_VIEW"];
    mocks.get.mockResolvedValue({ data: [
      row,
      { ...row, concessionId: "c2", installmentStatus: "PAID" },
      { ...row, concessionId: "c3", status: "REJECTED", decidedByName: "Principal Rao", decidedAt: "2026-12-21T10:00:00Z", rejectReason: "No proof was given" },
      { ...row, concessionId: "c4", status: "APPLIED", decidedByName: null, decidedAt: null },
    ] });
  });

  it("says who a request waits for, what was decided and why", async () => {
    show();
    expect(await screen.findByText("Waiting for Management")).toBeInTheDocument();
    expect(screen.getByText(/paid or cancelled after the request/)).toBeInTheDocument();
    expect(screen.getByText("Principal Rao, 21 Dec 2026: No proof was given")).toBeInTheDocument();
    expect(screen.getAllByText("Tuition, instalment 2")).toHaveLength(4);
    expect(screen.getAllByRole("link", { name: "Asha Rao" })[0]).toHaveAttribute("href", "/finance/accounts?account=a1");
    expect(screen.getByRole("link", { name: "Ask for a discount" })).toHaveAttribute("href", "/finance/accounts");
  });

  it("filters by status, and somebody who only approves is not offered to ask", async () => {
    mocks.actions = ["CONCESSION_APPROVE"];
    const user = userEvent.setup();
    show();
    await screen.findByText("Waiting for Management");
    expect(screen.queryByRole("link")).not.toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText("Show"), "REJECTED");
    await waitFor(() => expect(mocks.get).toHaveBeenLastCalledWith("/tenants/t1/concessions", { params: { institutionId: "school-1", status: "REJECTED" } }));
  });

  it("shows the empty, denied and failed states", async () => {
    mocks.get.mockResolvedValue({ data: [] });
    const first = show();
    expect(await screen.findByText("No discount was asked for yet.")).toBeInTheDocument();
    first.unmount();
    mocks.get.mockRejectedValue(Object.assign(new Error("x"), { isAxiosError: true, response: { status: 403, data: {} } }));
    const second = show();
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
    second.unmount();
    mocks.get.mockRejectedValue(new Error("x"));
    show();
    expect(await screen.findByRole("button", { name: "Try again" })).toBeInTheDocument();
  });
});
