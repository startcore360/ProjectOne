import { useEffect, useRef, useState } from "react";
import api from "../../../services/axios";
import { Button, PageHeader, SelectField, TextField } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import StaffInvoiceList from "../components/StaffInvoiceList";

type FeeAccountOption = { accountId: string; studentName: string; institutionName: string };

type Invoice = {
  invoiceId: string;
  installmentNumber: number;
  dueDate: string;
  baseAmount: number;
  concessionAmount: number;
  scholarshipAmount: number;
  lateFeeAmount: number;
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
      <main className="app-page">
        <PageHeader title="Fee invoices" description="Student fee invoices and instalments, with what has been paid and what is still due." />
        <StaffInvoiceList tenantId={tenantId} />
      </main>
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
    <main className="app-page">
      <PageHeader title="Fee invoices" description="See your fee invoices and instalments, along with any concessions, scholarships and late fees. Check what has been paid and how much is still due." />
      <form onSubmit={loadInvoices} className="app-form app-panel" style={{ padding: "var(--space-5)" }}>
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
      </form>
      {accountsLoading && <p role="status" className="text-sm text-slate-500">Loading your fee accounts…</p>}
      {accountsError && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">{accountsError}</div>}
      {error && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800">{error}</div>}
      <section className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-sm">
        <div className="border-b border-slate-200 px-4 py-3"><h2 className="font-semibold text-slate-900">Installment schedule</h2></div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-4 py-3">Installment</th><th className="px-4 py-3">Due date</th><th className="px-4 py-3">Base</th><th className="px-4 py-3">Concession / scholarship</th><th className="px-4 py-3">Late fee</th><th className="px-4 py-3">Paid</th><th className="px-4 py-3">Outstanding</th><th className="px-4 py-3">Status</th></tr></thead>
            <tbody className="divide-y divide-slate-100">
              {busy && <tr><td colSpan={8} className="px-4 py-8 text-center text-slate-500">Loading invoices…</td></tr>}
              {!busy && invoices.map((invoice) => <tr key={invoice.invoiceId}>
                <td className="px-4 py-3">#{invoice.installmentNumber}</td>
                <td className="px-4 py-3">{invoice.dueDate}</td>
                <td className="px-4 py-3 tabular-nums">{money(invoice.baseAmount)}</td>
                <td className="px-4 py-3 tabular-nums">{money(Number(invoice.concessionAmount) + Number(invoice.scholarshipAmount))}</td>
                <td className="px-4 py-3 tabular-nums">{money(invoice.lateFeeAmount)}</td>
                <td className="px-4 py-3 tabular-nums">{money(invoice.paidAmount)}</td>
                <td className="px-4 py-3 font-semibold tabular-nums">{money(invoice.outstandingAmount)}</td>
                <td className="px-4 py-3"><span className="rounded-full bg-slate-100 px-2 py-1 text-xs font-medium text-slate-700">{invoice.status}</span></td>
              </tr>)}
              {!busy && !error && invoices.length === 0 && <tr><td colSpan={8} className="px-4 py-8 text-center text-slate-500">{hasLoadedInvoices ? "No invoices were found for this student." : "Choose a student to see their invoices."}</td></tr>}
            </tbody>
          </table>
        </div>
      </section>
    </main>
  );
}
