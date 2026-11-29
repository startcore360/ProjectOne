import type { FormEvent } from "react";
import { Button, Modal, Notice, SelectField, TextField } from "../../../../design-system/components";
import type { TenantActivationPaymentOption } from "../../api/platformTenantService";
import type { Tenant } from "../common/types";

export interface ActivateTenantModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (e: FormEvent<HTMLFormElement>) => void;
  tenant: Tenant | null;
  paymentOptions: TenantActivationPaymentOption[];
  paymentOptionsLoading: boolean;
  paymentOptionsError: string;
  selectedInvoiceId: string;
  setSelectedInvoiceId: (val: string) => void;
  activateNote: string;
  setActivateNote: (val: string) => void;
  activating: boolean;
  activateError: string;
}

export function ActivateTenantModal({
  isOpen,
  onClose,
  onSubmit,
  tenant,
  paymentOptions,
  paymentOptionsLoading,
  paymentOptionsError,
  selectedInvoiceId,
  setSelectedInvoiceId,
  activateNote,
  setActivateNote,
  activating,
  activateError,
}: ActivateTenantModalProps) {
  return (
    <Modal
      isOpen={isOpen && !!tenant}
      onClose={onClose}
      kicker="TENANT GO-LIVE"
      title={tenant ? `Activate Tenant: ${tenant.name}` : "Activate Tenant"}
      titleId="tenant-activate-title"
      description="Verify payment and confirm readiness before activating the tenant."
      size="sm"
    >
      <form onSubmit={onSubmit}>
        {activateError && (
          <div style={{ marginBottom: "var(--space-4)" }}>
            <Notice tone="danger">{activateError}</Notice>
          </div>
        )}
        <div style={{ marginBottom: "var(--space-4)" }}>
          <SelectField
            id="activation-payment-select"
            label="Verified paid invoice / transaction *"
            required
            value={selectedInvoiceId}
            disabled={paymentOptionsLoading || paymentOptions.length === 0}
            error={paymentOptionsError}
            hint="Only paid invoices recorded against this tenant can be selected."
            onChange={(e) => setSelectedInvoiceId(e.target.value)}
            options={[
              { value: "", label: paymentOptionsLoading ? "Loading paid invoices…" : "Select a verified paid invoice", disabled: true },
              ...paymentOptions.map((payment) => {
                const amount = new Intl.NumberFormat("en-IN", {
                  style: "currency",
                  currency: payment.currencyCode || "INR",
                }).format(payment.totalAmount);
                const paidDate = payment.paidAt ? new Date(payment.paidAt).toLocaleDateString("en-IN") : "date unavailable";
                const reference = payment.paymentReference?.trim() || payment.invoiceNumber;
                return {
                  value: payment.invoiceId,
                  label: `${reference} · ${payment.invoiceNumber} · ${amount} · Paid ${paidDate}`,
                };
              }),
            ]}
          />
          {!paymentOptionsLoading && !paymentOptionsError && paymentOptions.length === 0 && (
            <div style={{ marginTop: "var(--space-2)" }}>
              <Notice tone="warning">No verified paid invoices are available for this tenant. Record and verify a payment in Billing &amp; Planning before activation.</Notice>
            </div>
          )}
        </div>
        <div style={{ marginBottom: "var(--space-4)" }}>
          <TextField
            id="activate-note-input"
            label="Activation Note"
            value={activateNote}
            onChange={(e) => setActivateNote(e.target.value)}
            placeholder="e.g. Verified by finance desk"
          />
        </div>
        <footer style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)" }}>
          <Button type="button" variant="secondary" onClick={onClose} disabled={activating}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" busy={activating}
            disabled={activating || paymentOptionsLoading || !selectedInvoiceId || paymentOptions.length === 0}>
            Confirm Activation
          </Button>
        </footer>
      </form>
    </Modal>
  );
}
