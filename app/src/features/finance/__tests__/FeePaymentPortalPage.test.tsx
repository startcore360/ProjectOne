import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import FeePaymentPortalPage from "../pages/FeePaymentPortalPage";

const mocks = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  useAppSelector: vi.fn(),
}));

vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post } }));
vi.mock("../../../store/hooks", () => ({ useAppSelector: mocks.useAppSelector }));

describe("FeePaymentPortalPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useAppSelector.mockReturnValue("tenant-123");
    mocks.get.mockImplementation((url: string) => {
      if (url.includes("/me/student-fee-accounts")) {
        return Promise.resolve({ data: [{ accountId: "account-123", studentProfileId: "child-1", studentName: "Test Student", institutionName: "Test College" }] });
      }
      if (url.endsWith("/ledger")) return Promise.resolve({ data: { entries: [] } });
      return Promise.resolve({ data: [
        { invoiceId: "installment-1", installmentNumber: 1, dueDate: "2026-12-01", outstandingAmount: 1200, status: "ISSUED" },
        { invoiceId: "installment-2", installmentNumber: 2, dueDate: "2027-01-01", outstandingAmount: 0, status: "PAID" },
      ] });
    });
    mocks.post.mockResolvedValue({ data: {
      paymentId: "payment-123", provider: "RAZORPAY", providerOrderId: "order-123",
      amount: 1200, currency: "INR", keyId: "rzp_test_public",
    } });
  });

  it("loads account invoices and starts checkout only for selected outstanding installments", async () => {
    const user = userEvent.setup();
    render(<FeePaymentPortalPage />);

    await user.selectOptions(await screen.findByLabelText(/^Student/), "account-123");
    await user.click(screen.getByRole("button", { name: "Refresh" }));
    expect(await screen.findByText("Instalment #1")).toBeInTheDocument();
    expect(screen.getByText("Instalment #2")).toBeInTheDocument();

    const checkboxes = screen.getAllByRole("checkbox");
    expect(checkboxes[1]).toBeDisabled();
    await user.click(checkboxes[0]);
    await user.click(screen.getByRole("button", { name: /Continue to payment/ }));

    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith(
      "/tenants/tenant-123/payments/checkout",
      expect.objectContaining({
        studentFeeAccountId: "account-123",
        installmentIds: ["installment-1"],
        provider: "RAZORPAY",
        requestKey: expect.any(String),
      }),
    ));
    expect(await screen.findByRole("dialog")).toBeInTheDocument();
    expect(screen.getByText(/confirmed only after the payment provider sends us a verified confirmation/)).toBeInTheDocument();
  });

  it("reuses the same idempotency key when a checkout request is retried after a transient failure", async () => {
    const user = userEvent.setup();
    mocks.post.mockRejectedValueOnce(new Error("temporary network failure")).mockResolvedValueOnce({ data: {
      paymentId: "payment-123", provider: "RAZORPAY", providerOrderId: "order-123",
      amount: 1200, currency: "INR", keyId: "rzp_test_public",
    } });
    render(<FeePaymentPortalPage />);

    await user.selectOptions(await screen.findByLabelText(/^Student/), "account-123");
    await user.click(await screen.findByRole("button", { name: "Refresh" }));
    expect(await screen.findByText("Instalment #1")).toBeInTheDocument();
    await user.click(screen.getAllByRole("checkbox")[0]);
    await user.click(screen.getByRole("button", { name: /Continue to payment/ }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Unable to start checkout");

    const firstRequestKey = mocks.post.mock.calls[0][1].requestKey;
    await user.click(screen.getByRole("button", { name: /Continue to payment/ }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledTimes(2));
    expect(mocks.post.mock.calls[1][1].requestKey).toBe(firstRequestKey);
  });

  describe("UX-05: opened from Pay fees", () => {
    const twoChildren = () => mocks.get.mockImplementation((url: string) => Promise.resolve({ data:
      url.includes("/me/student-fee-accounts")
        ? [
            { accountId: "account-1", studentProfileId: "child-1", studentName: "Asha", institutionName: "School" },
            { accountId: "account-2", studentProfileId: "child-2", studentName: "Ravi", institutionName: "School" },
          ]
        : url.endsWith("/ledger") ? { entries: [] }
        : [1, 2].map((n) => ({ invoiceId: `${url.includes("account-2") ? "ravi" : "asha"}-${n}`, installmentNumber: n,
            dueDate: "2027-01-10", outstandingAmount: 500 * n, status: "UNPAID" })) }));
    afterEach(() => window.history.replaceState(null, "", "/"));

    it("selects that child and instalment, loads without Refresh and shows a readable date", async () => {
      twoChildren();
      window.history.replaceState(null, "", "/guardian/payments?student=child-2&instalment=ravi-2");
      render(<FeePaymentPortalPage />);
      expect(await screen.findByText("Instalment #2")).toBeInTheDocument();
      expect(screen.getByLabelText(/^Student/)).toHaveValue("account-2");
      const [first, second] = screen.getAllByRole("checkbox");
      expect(first).not.toBeChecked();
      expect(second).toBeChecked();
      expect(screen.getAllByText(/Due 10 Jan 2027/)).toHaveLength(2);
      expect(mocks.post).not.toHaveBeenCalled();
    });

    it("drops the linked instalment when the parent changes to another child", async () => {
      const user = userEvent.setup();
      twoChildren();
      window.history.replaceState(null, "", "/guardian/payments?student=child-2&instalment=ravi-2");
      render(<FeePaymentPortalPage />);
      await screen.findByText("Instalment #2");
      await user.selectOptions(screen.getByLabelText(/^Student/), "account-1");
      await waitFor(() => expect(screen.getAllByRole("checkbox")).toHaveLength(2));
      screen.getAllByRole("checkbox").forEach((box) => expect(box).not.toBeChecked());
    });

    it("selects nobody for a child that is not in the list, or when there is a choice to make", async () => {
      twoChildren();
      window.history.replaceState(null, "", "/guardian/payments?student=someone-else&instalment=x");
      render(<FeePaymentPortalPage />);
      expect(await screen.findByLabelText(/^Student/)).toHaveValue("");
      expect(mocks.get.mock.calls.filter(([url]) => String(url).includes("/invoices"))).toHaveLength(0);
    });

    it("selects the only child automatically and never ticks a paid instalment", async () => {
      window.history.replaceState(null, "", "/guardian/payments?student=child-1&instalment=installment-2");
      render(<FeePaymentPortalPage />);
      expect(await screen.findByText("Instalment #2")).toBeInTheDocument();
      expect(screen.getByLabelText(/^Student/)).toHaveValue("account-123");
      screen.getAllByRole("checkbox").forEach((box) => expect(box).not.toBeChecked());
    });
  });

  it("does not allow a paid invoice to be selected", async () => {
    const user = userEvent.setup();
    render(<FeePaymentPortalPage />);
    await user.selectOptions(await screen.findByLabelText(/^Student/), "account-123");
    await user.click(screen.getByRole("button", { name: "Refresh" }));
    const paidRow = await screen.findByText("Instalment #2");
    expect(paidRow.closest("label")?.querySelector("input")).toBeDisabled();
  });

  it("lists the payments of the chosen child to open, without asking for a payment reference (FIN-04)", async () => {
    const user = userEvent.setup();
    const paid = { entryType: "PAYMENT", postingDate: "2026-12-15", receiptStatus: "ISSUED" };
    mocks.get.mockImplementation((url: string) => Promise.resolve({ data:
      url.includes("/me/student-fee-accounts") ? [{ accountId: "account-123", studentName: "Asha", institutionName: "School" }]
        : url.endsWith("/ledger") ? { entries: [
          // One payment for two instalments is one row; a cancelled receipt cannot be opened.
          { ...paid, paymentId: "pay-7", amount: 0.01, receiptLabel: "R26/7" },
          { ...paid, paymentId: "pay-7", amount: 5, receiptLabel: "R26/7" },
          { ...paid, paymentId: "pay-8", amount: 9, receiptLabel: "R26/8", receiptStatus: "VOID" },
        ] }
          : url.endsWith("/receipt") ? { receiptLabel: "R26/7", paymentId: "pay-7", studentName: "Asha", institutionName: "School",
            paidAt: "2026-12-15T10:00:00Z", paymentMethod: "STRIPE", amount: 5.01, allocations: [] }
            : [] }));
    render(<FeePaymentPortalPage />);
    expect(await screen.findByText("₹5.01")).toBeInTheDocument();
    expect(screen.getByText("R26/8 (cancelled)")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "View receipt" }));
    expect(await screen.findByText("Official fee receipt")).toBeInTheDocument();
    expect(mocks.get).toHaveBeenCalledWith("/tenants/tenant-123/payments/pay-7/receipt");
    expect(screen.queryByLabelText("Payment reference")).not.toBeInTheDocument();
  });
});
