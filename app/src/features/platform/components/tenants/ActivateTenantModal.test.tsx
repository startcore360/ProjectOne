import { fireEvent, render, screen } from "@testing-library/react";
import type { ComponentProps } from "react";
import { describe, expect, it, vi } from "vitest";
import { ActivateTenantModal } from "./ActivateTenantModal";
import type { Tenant } from "../common/types";

const tenant = {
  id: "tenant-1",
  name: "Delhi World Public School",
} as Tenant;

const paymentOptions = [{
  invoiceId: "invoice-1",
  invoiceNumber: "INV-2026-0001",
  paymentReference: "PAY-2026-X8841",
  totalAmount: 499,
  currencyCode: "INR",
  paidAt: "2026-11-20T10:00:00Z",
  status: "PAID" as const,
}];

function renderModal(overrides: Partial<ComponentProps<typeof ActivateTenantModal>> = {}) {
  return render(
    <ActivateTenantModal
      isOpen
      onClose={vi.fn()}
      onSubmit={(event) => event.preventDefault()}
      tenant={tenant}
      activationReadiness={{ tenantId: "tenant-1", ready: true, blockers: [] }}
      activationReadinessLoading={false}
      activationReadinessError=""
      paymentOptions={paymentOptions}
      paymentOptionsLoading={false}
      paymentOptionsError=""
      selectedInvoiceId=""
      setSelectedInvoiceId={vi.fn()}
      activateNote=""
      setActivateNote={vi.fn()}
      activating={false}
      activateError=""
      {...overrides}
    />,
  );
}

describe("ActivateTenantModal", () => {
  it("shows verified payment records instead of a free-text reference", () => {
    renderModal();
    expect(screen.getByLabelText(/verified paid invoice/i)).toBeInTheDocument();
    expect(screen.getByRole("option", { name: /PAY-2026-X8841.*INV-2026-0001/ })).toBeInTheDocument();
    expect(screen.queryByLabelText(/payment \/ transaction reference/i)).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: /confirm activation/i })).toBeDisabled();
  });

  it("returns the selected invoice ID to the parent", () => {
    const setSelectedInvoiceId = vi.fn();
    renderModal({ setSelectedInvoiceId });
    fireEvent.change(screen.getByLabelText(/verified paid invoice/i), { target: { value: "invoice-1" } });
    expect(setSelectedInvoiceId).toHaveBeenCalledWith("invoice-1");
  });
});
