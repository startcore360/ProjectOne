import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import PrintableFeeReceipt, { type FeeReceiptDetails } from "../components/PrintableFeeReceipt";

const receipt: FeeReceiptDetails = {
  receiptLabel: "EDU/2026/0001",
  paymentId: "payment-123",
  studentName: "Test Student",
  studentCode: "S-1",
  institutionName: "Test College",
  paidAt: "2026-11-26T10:00:00Z",
  paymentMethod: "RAZORPAY",
  amount: 1200,
  currency: "INR",
  allocations: [
    { installmentNumber: 1, dueDate: "2026-12-01", amount: 1199.99 },
    { installmentNumber: 1, dueDate: "2026-12-05", amount: 0.01, libraryFine: true },
  ],
};

describe("PrintableFeeReceipt", () => {
  it("shows the receipt in plain words, without internal references", () => {
    const { container } = render(<PrintableFeeReceipt receipt={receipt} />);
    expect(screen.getByText("EDU/2026/0001")).toBeInTheDocument();
    expect(screen.getByText("Test Student (S-1)")).toBeInTheDocument();
    expect(screen.getByText("Test College")).toBeInTheDocument();
    expect(screen.getByText("Online (Razorpay)")).toBeInTheDocument();
    expect(screen.getByText("Instalment 1")).toBeInTheDocument();
    expect(screen.getByText("Library fine")).toBeInTheDocument();
    expect(screen.getByText("₹0.01")).toBeInTheDocument();
    expect(screen.queryByText(/payment-123/)).not.toBeInTheDocument();
    // The print style finds the receipt by this class, and a button must never be on the paper.
    expect(container.querySelector("article.fee-receipt-sheet")).toBeInTheDocument();
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });
});
