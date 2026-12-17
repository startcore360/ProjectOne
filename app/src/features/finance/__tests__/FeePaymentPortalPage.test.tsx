import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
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
        return Promise.resolve({ data: [{ accountId: "account-123", studentName: "Test Student", institutionName: "Test College" }] });
      }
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
    expect(await screen.findByText("Installment #1")).toBeInTheDocument();
    expect(screen.getByText("Installment #2")).toBeInTheDocument();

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
    expect(await screen.findByText("Installment #1")).toBeInTheDocument();
    await user.click(screen.getAllByRole("checkbox")[0]);
    await user.click(screen.getByRole("button", { name: /Continue to payment/ }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Unable to start checkout");

    const firstRequestKey = mocks.post.mock.calls[0][1].requestKey;
    await user.click(screen.getByRole("button", { name: /Continue to payment/ }));
    await waitFor(() => expect(mocks.post).toHaveBeenCalledTimes(2));
    expect(mocks.post.mock.calls[1][1].requestKey).toBe(firstRequestKey);
  });

  it("does not allow a paid invoice to be selected", async () => {
    const user = userEvent.setup();
    render(<FeePaymentPortalPage />);
    await user.selectOptions(await screen.findByLabelText(/^Student/), "account-123");
    await user.click(screen.getByRole("button", { name: "Refresh" }));
    const paidRow = await screen.findByText("Installment #2");
    expect(paidRow.closest("label")?.querySelector("input")).toBeDisabled();
  });
});
