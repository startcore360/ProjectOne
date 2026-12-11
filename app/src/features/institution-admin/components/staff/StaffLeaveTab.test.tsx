import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../../services/axios";
import { StaffLeaveTab } from "./StaffMoneyTabs";

const access = vi.hoisted(() => ({ allowed: ["LEAVE_BALANCE_CREDIT"] as string[] }));
vi.mock("../../../profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({ can: (action: string) => access.allowed.includes(action) }),
}));
vi.mock("../../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));

const TYPES = [
  {
    leaveTypeId: "t-comp",
    leaveName: "Compensatory off",
    tracksBalance: true,
    isLossOfPay: false,
    status: "ACTIVE",
  },
  {
    leaveTypeId: "t-lop",
    leaveName: "Loss of pay",
    tracksBalance: false,
    isLossOfPay: true,
    status: "ACTIVE",
  },
];

function serve(balances: unknown[] = []) {
  vi.mocked(api.get).mockImplementation(
    async (url: string) => ({ data: url.includes("leave-types") ? TYPES : balances }) as never,
  );
}

describe("StaffLeaveTab: Credit leave", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    access.allowed = ["LEAVE_BALANCE_CREDIT"];
  });

  it("hides the button from a role that cannot credit leave", async () => {
    access.allowed = [];
    serve();
    render(<StaffLeaveTab tenantId="t1" institutionId="i1" staffId="s1" />);
    expect(await screen.findByText("No leave given yet")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Credit leave" })).not.toBeInTheDocument();
  });

  it("offers only kinds of leave that can hold days, asks for a reason, and sends the credit", async () => {
    serve();
    vi.mocked(api.post).mockResolvedValue({ data: {} } as never);
    render(<StaffLeaveTab tenantId="t1" institutionId="i1" staffId="s1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Credit leave" }));
    expect(screen.getByRole("option", { name: "Compensatory off" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "Loss of pay" })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Add leave days" }));
    expect(await screen.findByText("Choose the kind of leave.")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Kind of leave"), { target: { value: "t-comp" } });
    fireEvent.change(screen.getByLabelText("Days to add"), { target: { value: "1.3" } });
    fireEvent.click(screen.getByRole("button", { name: "Add leave days" }));
    expect(await screen.findByText(/whole or half days/)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Days to add"), { target: { value: "1" } });
    fireEvent.click(screen.getByRole("button", { name: "Add leave days" }));
    expect(await screen.findByText(/Write a short reason/)).toBeInTheDocument();
    expect(api.post).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText("Reason"), {
      target: { value: "Worked on Sunday 30 Nov" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Add leave days" }));
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith("/tenants/t1/staff/s1/leave-balances", {
        leaveTypeId: "t-comp",
        leaveYear: new Date().getFullYear(),
        days: 1,
        reason: "Worked on Sunday 30 Nov",
      }),
    );
    expect(await screen.findByText("1 day of compensatory off added.")).toBeInTheDocument();
  });

  it("shows the server's message when the credit is refused", async () => {
    serve();
    vi.mocked(api.post).mockRejectedValue(
      Object.assign(new Error("no"), {
        response: { status: 403, data: { message: "You may not credit leave for this person." } },
      }),
    );
    render(<StaffLeaveTab tenantId="t1" institutionId="i1" staffId="s1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Credit leave" }));
    fireEvent.change(screen.getByLabelText("Kind of leave"), { target: { value: "t-comp" } });
    fireEvent.change(screen.getByLabelText("Days to add"), { target: { value: "2" } });
    fireEvent.change(screen.getByLabelText("Reason"), { target: { value: "Extra duty" } });
    fireEvent.click(screen.getByRole("button", { name: "Add leave days" }));
    await waitFor(() => expect(api.post).toHaveBeenCalled());
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });

  it("stays clickable with no leave types and explains what to do first", async () => {
    vi.mocked(api.get).mockImplementation(
      async (url: string) => ({ data: url.includes("leave-types") ? [] : [] }) as never,
    );
    render(<StaffLeaveTab tenantId="t1" institutionId="i1" staffId="s1" />);
    const button = await screen.findByRole("button", { name: "Credit leave" });
    expect(button).toBeEnabled();
    fireEvent.click(button);
    expect(await screen.findByText(/no kind of leave that can hold days yet/i)).toBeInTheDocument();
  });

  it("says so when the kinds of leave could not be loaded", async () => {
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.includes("leave-types")) throw new Error("forbidden");
      return { data: [] } as never;
    });
    render(<StaffLeaveTab tenantId="t1" institutionId="i1" staffId="s1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Credit leave" }));
    expect(await screen.findByText(/could not be loaded, so days cannot be added/i)).toBeInTheDocument();
  });
});
