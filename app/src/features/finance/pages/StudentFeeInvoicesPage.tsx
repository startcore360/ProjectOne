import { useState, type FormEvent } from "react";
import { Form, Button, DataTable, ErrorState, Notice, PageHeader, Panel, SelectField, SkeletonCard, SkeletonText, StatusBadge, TextField } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import ReceiptDialog from "../components/ReceiptDialog";
import StaffInvoiceList from "../components/StaffInvoiceList";
import { formatDay } from "../../../utils/dateUtils";
import { money } from "../lib/feeText";
import { useFeeData } from "../lib/useFeeData";

type FeeAccountOption = { accountId: string; studentName: string; institutionName: string };

type Invoice = {
  invoiceId: string;
  installmentNumber: number;
  dueDate: string;
  baseAmount: number;
  concessionAmount: number;
  scholarshipAmount: number;
  lateFeeAmount: number;
  lateFeeWaiverAmount?: number;
  paidAmount: number;
  netDue: number;
  outstandingAmount: number;
  status: string;
  receiptPaymentId?: string | null;
};

export default function StudentFeeInvoicesPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const seesLedger = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions?.includes("LEDGER_VIEW") === true);

  if (seesLedger && tenantId) {
    return (
      <div className="app-page">
        <PageHeader title="Fee invoices" description="Student fee invoices and instalments, with what has been paid and what is still due." />
        <StaffInvoiceList tenantId={tenantId} />
      </div>
    );
  }
  return <OwnFeeInvoices tenantId={tenantId} />;
}

/** Students and parents: the invoices of their own linked fee accounts. */
function OwnFeeInvoices({ tenantId }: { tenantId: string | null | undefined }) {
  const mine = useFeeData<FeeAccountOption[]>(tenantId ? `/tenants/${tenantId}/me/student-fee-accounts` : null);
  const accounts = mine.data ?? [];
  const [chosenId, setChosenId] = useState("");
  // A typed reference is looked up only after "Show invoices", so a half-typed one is never asked for.
  const [submittedId, setSubmittedId] = useState("");
  const [receiptPaymentId, setReceiptPaymentId] = useState("");
  // With one student (the usual case) the invoices are on screen at once.
  const accountId = chosenId || (accounts.length === 1 ? accounts[0].accountId : "");
  const listed = accounts.some((account) => account.accountId === accountId);
  const shownId = listed ? accountId : submittedId === accountId.trim() ? submittedId : "";
  const { data: invoices, loading, busy, error, reload } = useFeeData<Invoice[]>(
    tenantId && shownId ? `/tenants/${tenantId}/student-fee-accounts/${encodeURIComponent(shownId)}/invoices` : null);

  function showInvoices(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (shownId) reload();
    else setSubmittedId(accountId.trim());
  }

  return (
    <div className="app-page">
      <PageHeader title="Fee invoices" description="See your fee invoices and instalments, along with any concessions, scholarships and late fees. Check what has been paid and how much is still due." />
      <Form onSubmit={showInvoices} className="app-form app-panel" style={{ padding: "var(--space-5)" }}>
        <div className="app-form-grid">
          {accounts.length > 0 ? (
            <SelectField id="fee-account" label="Student" required value={accountId}
              onChange={(e) => setChosenId(e.target.value)}>
              <option value="">Choose a student</option>
              {accounts.map((account) => <option key={account.accountId} value={account.accountId}>{account.studentName} · {account.institutionName}</option>)}
            </SelectField>
          ) : (
            <TextField id="fee-account-reference" label="Fee account reference" required value={accountId}
              onChange={(e) => setChosenId(e.target.value)}
              hint="No accounts are linked to you. Paste the reference shown on a receipt, or contact the school office."
              placeholder="Fee account reference" />
          )}
          <div className="app-inline-actions" style={{ alignSelf: "end" }}>
            <Button type="submit" busy={busy} disabled={busy || !accountId.trim()}>Show invoices</Button>
          </div>
        </div>
      </Form>
      {mine.loading && <div role="status" aria-label="Loading your fee accounts"><SkeletonCard><SkeletonText height="1rem" width="50%" /></SkeletonCard></div>}
      {mine.error ? (
        <ErrorState title="Your fee accounts did not load" message="Unable to load your fee accounts. Check your connection and try again."
          action={<Button variant="secondary" size="sm" onClick={mine.reload}>Try again</Button>} />
      ) : null}
      {!mine.loading && !mine.error && accounts.length === 0 && (
        <Notice tone="info">
          No fee account is linked to you yet. The school creates it when a fee structure is given to your child, and only the
          primary parent sees it here. Please ask the school office. If you already have a reference from a receipt, you can enter it below.
        </Notice>
      )}
      {error ? (
        <ErrorState title="The invoices did not load" message="Unable to retrieve invoices. Check the fee account and try again. If it happens again, ask the school office."
          action={<Button variant="secondary" size="sm" onClick={reload}>Try again</Button>} />
      ) : null}
      <Panel title="Instalments">
        <DataTable
          headers={["Instalment", "Due date", "Base", "Concession / scholarship", "Late fee", "Paid", "Still to pay", "Status", "Action"]}
          ariaLabel="Instalments"
          loading={loading}
          loadingLabel="Loading invoices"
          empty={!error && !invoices?.length}
          emptyMessage={invoices ? "No invoices were found for this student." : "Choose a student to see their invoices."}
        >
          {invoices?.map((invoice) => <tr key={invoice.invoiceId}>
            <td>#{invoice.installmentNumber}</td>
            <td>{formatDay(invoice.dueDate)}</td>
            <td>{money(invoice.baseAmount)}</td>
            <td>{money(Number(invoice.concessionAmount) + Number(invoice.scholarshipAmount))}</td>
            <td>{money(Number(invoice.lateFeeAmount) - Number(invoice.lateFeeWaiverAmount ?? 0))}</td>
            <td>{money(invoice.paidAmount)}</td>
            <td><strong>{money(invoice.outstandingAmount)}</strong></td>
            <td><StatusBadge value={invoice.status} /></td>
            <td>{invoice.receiptPaymentId
              ? <Button size="sm" variant="secondary" aria-label={`View the receipt of instalment ${invoice.installmentNumber}`} onClick={() => setReceiptPaymentId(invoice.receiptPaymentId!)}>View receipt</Button>
              : null}</td>
          </tr>)}
        </DataTable>
      </Panel>
      {tenantId && receiptPaymentId && <ReceiptDialog tenantId={tenantId} paymentId={receiptPaymentId} onClose={() => setReceiptPaymentId("")} />}
    </div>
  );
}
