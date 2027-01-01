import { useEffect, useRef, useState } from "react";
import api from "../../../services/axios";
import { Form, Button, DataTable, Notice, PageHeader, Panel, SelectField, SkeletonCard, SkeletonText, StatusBadge, TextField } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import StaffInvoiceList from "../components/StaffInvoiceList";
import { formatDay } from "../../../utils/dateUtils";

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
  const [accountId, setAccountId] = useState("");
  const [accounts, setAccounts] = useState<FeeAccountOption[]>([]);
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [busy, setBusy] = useState(false);
  const [accountsLoading, setAccountsLoading] = useState(Boolean(tenantId));
  const [accountsError, setAccountsError] = useState("");
  const [hasLoadedInvoices, setHasLoadedInvoices] = useState(false);
  const [error, setError] = useState("");
  const loadingRef = useRef(false);

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    void api.get<FeeAccountOption[]>(`/tenants/${tenantId}/me/student-fee-accounts`)
      .then((response) => { if (active) { setAccounts(response.data); setAccountsError(""); } })
      .catch(() => { if (active) setAccountsError("Unable to load your fee accounts. Check your access and retry."); })
      .finally(() => { if (active) setAccountsLoading(false); });
    return () => { active = false; };
  }, [tenantId]);

  // One linked account (the usual case for a parent or student): select it so the invoices are already on screen.
  useEffect(() => {
    if (accounts.length === 1) setAccountId((current) => current || accounts[0].accountId);
  }, [accounts]);

  async function loadInvoices(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId || !accountId.trim() || loadingRef.current) return;
    loadingRef.current = true;
    setBusy(true);
    setHasLoadedInvoices(false);
    setError("");
    try {
      const response = await api.get<Invoice[]>(`/tenants/${tenantId}/student-fee-accounts/${accountId.trim()}/invoices`);
      setInvoices(response.data);
      setHasLoadedInvoices(true);
    } catch {
      setError("Unable to retrieve invoices. Confirm the fee account and your access permissions.");
      setInvoices([]);
      setHasLoadedInvoices(false);
    } finally {
      loadingRef.current = false;
      setBusy(false);
    }
  }

  const money = (value: number) => new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(Number(value || 0));

  return (
    <div className="app-page">
      <PageHeader title="Fee invoices" description="See your fee invoices and instalments, along with any concessions, scholarships and late fees. Check what has been paid and how much is still due." />
      <Form onSubmit={loadInvoices} className="app-form app-panel" style={{ padding: "var(--space-5)" }}>
        <div className="app-form-grid">
          {accounts.length > 0 ? (
            <SelectField id="fee-account" label="Student" required value={accountId}
              onChange={(e) => { setAccountId(e.target.value); setInvoices([]); setHasLoadedInvoices(false); setError(""); }}>
              <option value="">Choose a student</option>
              {accounts.map((account) => <option key={account.accountId} value={account.accountId}>{account.studentName} · {account.institutionName}</option>)}
            </SelectField>
          ) : (
            <TextField id="fee-account-reference" label="Fee account reference" required value={accountId}
              onChange={(e) => { setAccountId(e.target.value); setInvoices([]); setHasLoadedInvoices(false); setError(""); }}
              hint="No accounts are linked to you. Paste the reference shown on a receipt, or contact the school office."
              placeholder="Fee account reference" />
          )}
          <div className="app-inline-actions" style={{ alignSelf: "end" }}>
            <Button type="submit" busy={busy} disabled={busy || !accountId.trim()}>Show invoices</Button>
          </div>
        </div>
      </Form>
      {accountsLoading && <div role="status" aria-label="Loading your fee accounts"><SkeletonCard><SkeletonText height="1rem" width="50%" /></SkeletonCard></div>}
      {accountsError && <Notice tone="danger">{accountsError}</Notice>}
      {!accountsLoading && !accountsError && accounts.length === 0 && (
        <Notice tone="info">
          No fee account is linked to you yet. The school creates it when a fee structure is given to your child, and only the
          primary parent sees it here. Please ask the school office. If you already have a reference from a receipt, you can enter it below.
        </Notice>
      )}
      {error && <Notice tone="danger">{error}</Notice>}
      <Panel title="Installment schedule">
        <DataTable
          headers={["Installment", "Due date", "Base", "Concession / scholarship", "Late fee", "Paid", "Outstanding", "Status"]}
          ariaLabel="Installment schedule"
          loading={busy}
          loadingLabel="Loading invoices"
          empty={!busy && !error && invoices.length === 0}
          emptyMessage={hasLoadedInvoices ? "No invoices were found for this student." : "Choose a student to see their invoices."}
        >
          {invoices.map((invoice) => <tr key={invoice.invoiceId}>
            <td>#{invoice.installmentNumber}</td>
            <td>{formatDay(invoice.dueDate)}</td>
            <td>{money(invoice.baseAmount)}</td>
            <td>{money(Number(invoice.concessionAmount) + Number(invoice.scholarshipAmount))}</td>
            <td>{money(Number(invoice.lateFeeAmount) - Number(invoice.lateFeeWaiverAmount ?? 0))}</td>
            <td>{money(invoice.paidAmount)}</td>
            <td><strong>{money(invoice.outstandingAmount)}</strong></td>
            <td><StatusBadge value={invoice.status} /></td>
          </tr>)}
        </DataTable>
      </Panel>
    </div>
  );
}
