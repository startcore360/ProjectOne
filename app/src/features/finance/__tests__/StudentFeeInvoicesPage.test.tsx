import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import StudentFeeInvoicesPage from "../pages/StudentFeeInvoicesPage";

const mocks = vi.hoisted(() => ({
  get: vi.fn(),
  useAppSelector: vi.fn(),
}));

vi.mock("../../../services/axios", () => ({ default: { get: mocks.get } }));
vi.mock("../../../store/hooks", () => ({ useAppSelector: mocks.useAppSelector }));

function mockActions(allowedActions: string[]) {
  const state = { auth: { user: { tenantId: "tenant-123" } }, tenantPermissions: { current: { institutionId: "inst-1", allowedActions } } };
  mocks.useAppSelector.mockImplementation((selector: (s: typeof state) => unknown) => selector(state));
}

describe("StudentFeeInvoicesPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockActions([]);
    mocks.get.mockImplementation((url: string) => {
      if (url.includes("/me/student-fee-accounts")) {
        return Promise.resolve({ data: [{ accountId: "account-123", studentName: "Test Student", institutionName: "Test College" }] });
      }
      return Promise.resolve({ data: [{
        invoiceId: "invoice-1", installmentNumber: 1, dueDate: "2026-12-01",
        baseAmount: 1200, concessionAmount: 100, scholarshipAmount: 0,
        lateFeeAmount: 0, paidAmount: 0, netDue: 1100, outstandingAmount: 1100, status: "ISSUED",
      }] });
    });
  });

  it("loads and displays the server-calculated invoice balances", async () => {
    const user = userEvent.setup();
    render(<StudentFeeInvoicesPage />);

    // The linked student is chosen by name, not by typing an ID.
    await user.selectOptions(await screen.findByLabelText(/^Student/), "account-123");
    await user.click(screen.getByRole("button", { name: "Show invoices" }));

    expect(await screen.findByText("#1")).toBeInTheDocument();
    expect(screen.getByText(/₹1,100/)).toBeInTheDocument();
    expect(mocks.get).toHaveBeenCalledWith("/tenants/tenant-123/student-fee-accounts/account-123/invoices");
  });

  it("lists the institution's invoices for staff with ledger access", async () => {
    mockActions(["LEDGER_VIEW"]);
    mocks.get.mockResolvedValue({ data: [{
      invoiceId: "invoice-9", studentName: "Asha Rao", studentCode: "S-9", installmentNumber: 2, dueDate: "2026-12-10",
      netDue: 900, paidAmount: 0, outstandingAmount: 900, status: "UNPAID",
    }] });
    render(<StudentFeeInvoicesPage />);

    expect(await screen.findByText(/Asha Rao/)).toBeInTheDocument();
    expect(mocks.get).toHaveBeenCalledWith("/tenants/tenant-123/fee-invoices", { params: { institutionId: "inst-1", q: undefined } });
  });

  it("shows a recoverable error without presenting a false empty state", async () => {
    const user = userEvent.setup();
    mocks.get.mockImplementation((url: string) => {
      if (url.includes("/me/student-fee-accounts")) return Promise.resolve({ data: [] });
      return Promise.reject(new Error("forbidden"));
    });
    render(<StudentFeeInvoicesPage />);

    await user.type(await screen.findByLabelText(/Fee account reference/i), "account-outside-scope");
    await user.click(screen.getByRole("button", { name: "Show invoices" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("Unable to retrieve invoices");
    expect(screen.queryByText("Choose a student to see their invoices.")).not.toBeInTheDocument();
  });
});
