import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";
import CollectFeesPage from "../pages/CollectFeesPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }));

vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post } }));
vi.mock("../../../store/hooks", () => ({ useAppSelector: () => "tenant-1" }));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({
  useActiveInstitutionId: () => "inst-1",
}));
vi.mock("../../../hooks", () => ({ useInstitutions: () => ({ institutions: [] }) }));

const invoices = [
  {
    invoiceId: "inst-1-a",
    studentFeeAccountId: "acct-1",
    studentName: "Asha Rao",
    studentCode: "S-001",
    installmentNumber: 1,
    dueDate: "2026-04-01",
    netDue: 1200,
    paidAmount: 0,
    outstandingAmount: 1200,
    status: "OVERDUE",
  },
  {
    invoiceId: "inst-1-b",
    studentFeeAccountId: "acct-1",
    studentName: "Asha Rao",
    studentCode: "S-001",
    installmentNumber: 2,
    dueDate: "2026-07-01",
    netDue: 1000,
    paidAmount: 1000,
    outstandingAmount: 0,
    status: "PAID",
  },
];

const receipt = {
  receiptLabel: "RC-2026-0001",
  studentName: "Asha Rao",
  institutionName: "Green Valley School",
  paidAt: "2026-12-15T10:00:00Z",
  paymentMethod: "CASH",
  amount: 1200,
  currency: "INR",
  allocations: [{ installmentNumber: 1, dueDate: "2026-04-01", amount: 1200 }],
};

describe("CollectFeesPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.get.mockImplementation((url: string) => {
      if (url.includes("/receipt")) return Promise.resolve({ data: receipt });
      return Promise.resolve({ data: invoices });
    });
    mocks.post.mockResolvedValue({ data: { paymentId: "pay-1" } });
  });

  it("labels a library fine and leaves the school fee rows as they are", async () => {
    mocks.get.mockResolvedValue({ data: [invoices[0], { ...invoices[0], invoiceId: "fine-1", installmentNumber: 3, libraryFine: true }] });
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <CollectFeesPage />
      </MemoryRouter>,
    );
    await user.click(screen.getByRole("button", { name: "Search" }));
    await user.selectOptions(await screen.findByLabelText("Student"), "acct-1");
    expect(await screen.findAllByText("Library fine")).toHaveLength(1);
    expect(screen.getByRole("checkbox", { name: "Pay instalment 3, library fine" })).toBeEnabled();
    expect(screen.getByRole("checkbox", { name: "Pay instalment 1" })).toBeEnabled();
  });

  it("records a cash payment for the chosen full instalments and shows the receipt", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <CollectFeesPage />
      </MemoryRouter>,
    );

    await user.click(screen.getByRole("button", { name: "Search" }));
    await user.selectOptions(await screen.findByLabelText("Student"), "acct-1");

    // The paid instalment cannot be selected; the overdue one can.
    const checkboxes = await screen.findAllByRole("checkbox");
    expect(checkboxes[1]).toBeDisabled();
    await user.click(checkboxes[0]);

    await user.click(screen.getByRole("button", { name: "Record payment" }));

    await waitFor(() =>
      expect(mocks.post).toHaveBeenCalledWith(
        "/tenants/tenant-1/payments/offline",
        expect.objectContaining({
          studentFeeAccountId: "acct-1",
          installmentIds: ["inst-1-a"],
          amount: 1200,
          method: "CASH",
          requestKey: expect.any(String),
        }),
      ),
    );
    expect(await screen.findByText("Payment recorded")).toBeInTheDocument();
    expect(await screen.findByText("RC-2026-0001")).toBeInTheDocument();
  });

  it("does not look like a failed payment when the payment is saved but the receipt does not load", async () => {
    mocks.get.mockImplementation((url: string) =>
      url.includes("/receipt") ? Promise.reject(new Error("The receipt is not here yet.")) : Promise.resolve({ data: invoices }),
    );
    const user = userEvent.setup();
    render(<MemoryRouter><CollectFeesPage /></MemoryRouter>);
    await user.click(screen.getByRole("button", { name: "Search" }));
    await user.selectOptions(await screen.findByLabelText("Student"), "acct-1");
    await user.click(screen.getByRole("checkbox", { name: "Pay instalment 1" }));
    await user.click(screen.getByRole("button", { name: "Record payment" }));

    expect(await screen.findByText("The receipt did not open")).toBeInTheDocument();
    expect(screen.getByText("Payment recorded")).toBeInTheDocument();
    // The instalment is shown as paid, so it cannot be collected a second time.
    expect(screen.getByRole("checkbox", { name: "Pay instalment 1", hidden: true })).toBeDisabled();
    expect(mocks.post).toHaveBeenCalledTimes(1);
  });

  it("requires cheque details before a cheque payment can be recorded", async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <CollectFeesPage />
      </MemoryRouter>,
    );

    await user.click(screen.getByRole("button", { name: "Search" }));
    await user.selectOptions(await screen.findByLabelText("Student"), "acct-1");
    const checkboxes = await screen.findAllByRole("checkbox");
    await user.click(checkboxes[0]);
    await user.selectOptions(screen.getByLabelText("How was it paid?"), "CHEQUE");

    // Record stays disabled until cheque number, date and bank are filled in.
    expect(screen.getByRole("button", { name: "Record payment" })).toBeDisabled();
    expect(mocks.post).not.toHaveBeenCalled();
  });

  it("BC-13: says why no student is found and what to do", async () => {
    mocks.get.mockResolvedValue({ data: [] });
    const user = userEvent.setup();
    render(<MemoryRouter><CollectFeesPage /></MemoryRouter>);
    expect(screen.queryByText(/has a fee invoice yet/)).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Search" }));
    expect(await screen.findByText(/No student has a fee invoice yet/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open Fee structures" })).toHaveAttribute("href", "/finance/structures");
  });
});
