import { act, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { lineText, type LedgerLine } from "../lib/feeAccount";
import StudentAccountPage from "../pages/StudentAccountPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), actions: [] as string[] }));

vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (pick: (state: unknown) => unknown) => pick({
    auth: { user: { tenantId: "t1", userType: "STAFF" } },
    tenantPermissions: { current: { institutionId: "school-1", allowedActions: mocks.actions } },
  }),
}));

const line = (over: Partial<LedgerLine>): LedgerLine => ({
  ledgerEntryId: crypto.randomUUID(), postingDate: "2026-12-01", entryType: "CHARGE", direction: "DEBIT", amount: 1000,
  feeItemName: "Tuition", installmentNumber: 1, runningBalance: 1000, ...over,
});

const account = (name: string, over: Record<string, unknown> = {}) => ({
  account: { accountId: name, institutionId: "school-1", status: "ACTIVE", studentName: name, studentCode: "S-1", institutionName: "First school" },
  balance: { creditBalance: 0, stillToPay: 1000, overdue: 0, olderFeesNotListed: false },
  entries: [line({})], libraryFines: [], ...over,
});
const unpaid = {
  invoiceId: "inv-1", installmentNumber: 1, dueDate: "2026-12-10", baseAmount: 1000, concessionAmount: 0, scholarshipAmount: 0,
  lateFeeAmount: 0, paidAmount: 0, outstandingAmount: 1000, status: "ISSUED",
};
const options = { status: "UNPAID", netDue: 1000, waitingAmount: 0, availableAmount: 1000, monthLocked: false, feeItems: [{ feeHeadId: "tuition", name: "Tuition" }] };

function serve(routes: Record<string, unknown>) {
  mocks.get.mockImplementation((url: string) => {
    const match = Object.keys(routes).find((end) => url.endsWith(end));
    const answer = match ? routes[match] : [];
    return answer instanceof Error ? Promise.reject(answer) : Promise.resolve({ data: answer });
  });
}
const show = (address = "/finance/accounts?account=Asha") =>
  render(<MemoryRouter initialEntries={[address]}><StudentAccountPage /></MemoryRouter>);

describe("StudentAccountPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.actions = ["LEDGER_VIEW", "CONCESSION_REQUEST"];
  });

  it("finds a student and opens the account", async () => {
    const user = userEvent.setup();
    serve({
      "/student-fee-accounts": [{ accountId: "Asha", studentName: "Asha", studentCode: "S-1", stillToPay: 1000 }],
      "/ledger": account("Asha"), "/invoices": [unpaid],
    });
    show("/finance/accounts");
    expect(screen.getByRole("button", { name: "Search" })).toBeDisabled();
    await user.type(screen.getByLabelText("Student name or admission number"), " ash ");
    await user.click(screen.getByRole("button", { name: "Search" }));
    await user.click(await screen.findByRole("button", { name: "Open the account of Asha" }));
    expect(await screen.findByRole("heading", { name: "Asha" })).toBeInTheDocument();
    expect(mocks.get).toHaveBeenCalledWith("/tenants/t1/student-fee-accounts", { params: { institutionId: "school-1", q: "ash" } });
  });

  it("shows the lines newest first, with the balance, extra money and cancelled receipts", async () => {
    serve({
      "/ledger": account("Asha", {
        balance: { creditBalance: 200, stillToPay: 0, overdue: 0, olderFeesNotListed: false },
        entries: [
          line({}),
          line({ entryType: "PAYMENT", direction: "CREDIT", amount: 1200, feeItemName: null, paymentId: "p1", receiptLabel: "R26/1", receiptStatus: "ISSUED", runningBalance: -200 }),
          line({ entryType: "PAYMENT", direction: "CREDIT", amount: 0.01, feeItemName: null, paymentId: "p2", receiptLabel: "R26/2", receiptStatus: "VOID", runningBalance: -200.01 }),
        ],
      }),
      "/invoices": [{ ...unpaid, status: "PAID", outstandingAmount: 0, paidAmount: 1000, receiptPaymentId: "p1" }],
    });
    show();
    const rows = within(await screen.findByRole("region", { name: "Account lines" })).getAllByRole("row");
    expect(rows[1]).toHaveTextContent("₹0.01");
    expect(rows[1]).toHaveTextContent("R26/2 (cancelled)");
    expect(within(rows[1]).queryByRole("button")).not.toBeInTheDocument();
    expect(rows[2]).toHaveTextContent("₹200.00 extra");
    expect(rows[3]).toHaveTextContent("Tuition, instalment 1");
    expect(screen.getByRole("button", { name: "Open receipt R26/1" })).toBeInTheDocument();
    expect(await screen.findByRole("button", { name: "View the receipt of instalment 1" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Ask for a discount/ })).not.toBeInTheDocument();
  });

  it("says when older fees are not in the list and then shows no running balance", async () => {
    serve({ "/ledger": account("Asha", { balance: { creditBalance: 0, stillToPay: 5, overdue: 5, olderFeesNotListed: true } }), "/invoices": [unpaid] });
    show();
    expect(await screen.findByText(/those charges are not in this list/)).toBeInTheDocument();
    expect(screen.queryByRole("columnheader", { name: "Balance after" })).not.toBeInTheDocument();
  });

  it("shows an account with nothing in it as empty, not as an error", async () => {
    serve({ "/ledger": account("Asha", { entries: [] }), "/invoices": [] });
    show();
    expect(await screen.findByText("No lines yet")).toBeInTheDocument();
    expect(await screen.findByText("No fees were given to this student yet.")).toBeInTheDocument();
  });

  it("explains a refusal, and offers to try again after another failure", async () => {
    serve({ "/ledger": Object.assign(new Error("x"), { isAxiosError: true, response: { status: 403, data: {} } }) });
    const view = show();
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
    view.unmount();

    const user = userEvent.setup();
    serve({ "/ledger": Object.assign(new Error("x"), { isAxiosError: true, response: { status: 500, data: {} } }) });
    show();
    const again = await screen.findByRole("button", { name: "Try again" });
    serve({ "/ledger": account("Asha"), "/invoices": [] });
    await user.click(again);
    expect(await screen.findByRole("heading", { name: "Asha" })).toBeInTheDocument();
  });

  it("only looks at a closed account, and only people who may ask see the discount button", async () => {
    const closed = account("Asha");
    closed.account.status = "CLOSED";
    serve({ "/ledger": closed, "/invoices": [unpaid] });
    const view = show();
    expect(await screen.findByText(/This account is closed/)).toBeInTheDocument();
    await screen.findByText("Not paid");
    expect(screen.queryByRole("button", { name: /Ask for a discount/ })).not.toBeInTheDocument();
    view.unmount();

    mocks.actions = ["LEDGER_VIEW"];
    serve({ "/ledger": account("Asha"), "/invoices": [unpaid] });
    show();
    await screen.findByText("Not paid");
    expect(screen.queryByRole("button", { name: /Ask for a discount/ })).not.toBeInTheDocument();
  });

  it("asks to waive only the fine that is left, and loads the account again", async () => {
    mocks.actions = ["LEDGER_VIEW", "LATE_FEE_WAIVER_REQUEST"];
    mocks.post.mockResolvedValue({ data: { approvalChain: "Principal, then Management" } });
    serve({
      "/ledger": account("Asha"),
      "/invoices": [
        { ...unpaid, lateFeeAmount: 60, lateFeeWaiverAmount: 20, outstandingAmount: 1040 },
        { ...unpaid, invoiceId: "inv-2", installmentNumber: 2, lateFeeAmount: 30, lateFeeWaiverAmount: 30 },
        { ...unpaid, invoiceId: "inv-3", installmentNumber: 3, lateFeeAmount: 30, status: "PAID", outstandingAmount: 0 },
      ],
    });
    const user = userEvent.setup();
    show();
    const buttons = await screen.findAllByRole("button", { name: /Ask to waive the late fine/ });
    expect(buttons).toHaveLength(1);
    await user.click(buttons[0]);
    const dialog = await screen.findByRole("dialog");
    expect(dialog).toHaveTextContent("40");
    await user.type(within(dialog).getByRole("textbox"), "Hospital stay");
    const before = mocks.get.mock.calls.length;
    await user.click(within(dialog).getByRole("button", { name: /send|ask/i }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith(expect.stringContaining("/late-fee-waivers"), expect.objectContaining({ studentInstallmentId: "inv-1", reason: "Hospital stay" })));
    await waitFor(() => expect(mocks.get.mock.calls.length).toBeGreaterThan(before));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("a parent who switches child quickly never sees the other child's account", async () => {
    mocks.actions = ["FEE_VIEW_OWN", "RECEIPT_DOWNLOAD"];
    const answers: Record<string, (value: unknown) => void> = {};
    mocks.get.mockImplementation((url: string) => {
      if (url.endsWith("/me/student-fee-accounts")) {
        return Promise.resolve({ data: ["Asha", "Ravi"].map((name) => ({ accountId: name, studentName: name, institutionName: "School" })) });
      }
      if (url.endsWith("/ledger")) return new Promise((resolve) => { answers[url.includes("Asha") ? "Asha" : "Ravi"] = resolve; });
      return Promise.resolve({ data: [] });
    });
    const user = userEvent.setup();
    show("/finance/accounts");
    const student = await screen.findByLabelText("Student");
    await user.selectOptions(student, "Asha");
    await user.selectOptions(student, "Ravi");
    await act(async () => { answers.Ravi({ data: account("Ravi") }); });
    await act(async () => { answers.Asha({ data: account("Asha") }); });
    expect(screen.getByRole("heading", { name: "Ravi" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Asha" })).not.toBeInTheDocument();
    expect(screen.queryByLabelText("Student name or admission number")).not.toBeInTheDocument();
  });

  it("opens the only child at once, and tells a parent without an account what to do", async () => {
    mocks.actions = ["FEE_VIEW_OWN"];
    serve({ "/me/student-fee-accounts": [{ accountId: "Asha", studentName: "Asha", institutionName: "School" }], "/ledger": account("Asha"), "/invoices": [] });
    const view = show("/finance/accounts");
    expect(await screen.findByRole("heading", { name: "Asha" })).toBeInTheDocument();
    view.unmount();
    serve({ "/me/student-fee-accounts": [] });
    show("/finance/accounts");
    expect(await screen.findByText(/only the student\s+or the main parent sees it here/)).toBeInTheDocument();
  });

  describe("Ask for a discount", () => {
    const openForm = async (user: ReturnType<typeof userEvent.setup>, over: Partial<typeof options> = {}) => {
      serve({ "/ledger": account("Asha"), "/invoices": [unpaid], "/concession-options": { ...options, ...over } });
      show();
      await user.click(await screen.findByRole("button", { name: "Ask for a discount on instalment 1" }));
      return screen.findByRole("dialog");
    };

    it("sends the request and loads the account again", async () => {
      mocks.post.mockResolvedValue({ data: { status: "REQUESTED" } });
      const user = userEvent.setup();
      const dialog = await openForm(user);
      // The full amount is allowed; one paisa more is not.
      await user.type(await within(dialog).findByLabelText(/Discount amount/), "1000.01");
      await user.type(within(dialog).getByLabelText(/Reason/), " Brother studies here ");
      await user.click(within(dialog).getByRole("button", { name: "Send for approval" }));
      expect(mocks.post).not.toHaveBeenCalled();
      expect(within(dialog).getAllByText(/can be at most ₹1,000\.00/).length).toBeGreaterThan(0);

      await user.clear(within(dialog).getByLabelText(/Discount amount/));
      await user.type(within(dialog).getByLabelText(/Discount amount/), "1000");
      await user.click(within(dialog).getByRole("button", { name: "Send for approval" }));
      await waitFor(() => expect(mocks.post).toHaveBeenCalledWith("/tenants/t1/concessions", {
        studentFeeAccountId: "Asha", studentInstallmentId: "inv-1", feeHeadId: "tuition", amount: 1000, reason: "Brother studies here",
      }));
      await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
      expect(mocks.get.mock.calls.filter(([url]) => String(url).endsWith("/ledger"))).toHaveLength(2);
    });

    it("keeps what was typed when the server refuses, and shows the new limit", async () => {
      const user = userEvent.setup();
      const dialog = await openForm(user);
      await user.type(await within(dialog).findByLabelText(/Discount amount/), "0.01");
      await user.type(within(dialog).getByLabelText(/Reason/), "Help");
      mocks.post.mockRejectedValue(Object.assign(new Error("x"), { isAxiosError: true,
        response: { status: 422, data: { error: "This instalment is already paid or cancelled, so a discount cannot be asked for." } } }));
      serve({ "/ledger": account("Asha"), "/invoices": [unpaid], "/concession-options": { ...options, waitingAmount: 400, availableAmount: 600 } });
      await user.click(within(dialog).getByRole("button", { name: "Send for approval" }));
      expect(await screen.findByText(/already paid or cancelled/)).toBeInTheDocument();
      expect(await screen.findByText(/You can ask for up to ₹600\.00/)).toBeInTheDocument();
      expect(screen.getByLabelText(/Reason/)).toHaveValue("Help");
    });

    it("warns about a locked month, and closes the form when everything is already asked for", async () => {
      const user = userEvent.setup();
      await openForm(user, { monthLocked: true });
      expect(await screen.findByText(/accounts are locked/)).toBeInTheDocument();
      await user.click(screen.getByRole("button", { name: "Cancel" }));

      serve({ "/concession-options": { ...options, waitingAmount: 1000, availableAmount: 0 } });
      await user.click(screen.getByRole("button", { name: "Ask for a discount on instalment 1" }));
      expect(await screen.findByText(/already waiting for approval/)).toBeInTheDocument();
      expect(screen.queryByRole("button", { name: "Send for approval" })).not.toBeInTheDocument();
    });
  });
});

describe("lineText", () => {
  it("uses plain words for every kind of line", () => {
    expect(lineText(line({}))).toBe("Tuition, instalment 1");
    expect(lineText(line({ libraryFine: true, installmentNumber: 3 }))).toBe("Library fine, instalment 3");
    expect(lineText(line({ entryType: "CONCESSION" }))).toBe("Discount on Tuition, instalment 1");
    expect(lineText(line({ entryType: "CREDIT_APPLIED", feeItemName: null }))).toBe("Paid from the extra money, instalment 1");
    expect(lineText(line({ entryType: "REVERSAL", reversedEntryType: "PAYMENT", installmentNumber: null }))).toBe("Cancelled: Payment");
    expect(lineText(line({ entryType: "SOMETHING_NEW", installmentNumber: null }))).toBe("Correction");
  });
});
