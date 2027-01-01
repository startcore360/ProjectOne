import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import RazorpayCheckoutModal, { type CheckoutSession } from "../components/RazorpayCheckoutModal";
import PaymentHistory from "../components/PaymentHistory";
import PrintableFeeReceipt, { type FeeReceiptDetails } from "../components/PrintableFeeReceipt";
import {
  Button, EmptyState, ErrorState, Notice, PageHeader, Panel, SelectField, SkeletonCard, SkeletonText, StatusBadge, TextField,
} from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import { formatDay } from "../../../utils/dateUtils";
import "./FeePaymentPortalPage.css";

type Invoice = {
  invoiceId: string;
  studentInstallmentId?: string;
  installmentNumber: number;
  dueDate: string;
  outstandingAmount: number;
  status: string;
};

type Provider = "RAZORPAY" | "STRIPE";
type FeeAccountOption = { accountId: string; studentProfileId?: string; studentName: string; institutionName: string };

const canPayInvoice = (invoice: Invoice) =>
  Number(invoice.outstandingAmount) > 0 && invoice.status !== "PAID" && invoice.status !== "CANCELLED";

export default function FeePaymentPortalPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const notify = useFeedback();
  // Only staff who may see the ledger can open an account that is not their own by pasting its reference.
  const seesLedger = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions?.includes("LEDGER_VIEW") === true);
  const [accountId, setAccountId] = useState("");
  const [accounts, setAccounts] = useState<FeeAccountOption[]>([]);
  const [provider, setProvider] = useState<Provider>("RAZORPAY");
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [selected, setSelected] = useState<string[]>([]);
  const [session, setSession] = useState<CheckoutSession | null>(null);
  const [receipt, setReceipt] = useState<FeeReceiptDetails | null>(null);
  const [receiptPaymentId, setReceiptPaymentId] = useState(() => new URLSearchParams(window.location.search).get("paymentId") || "");
  const [busy, setBusy] = useState(false);
  const [accountsLoading, setAccountsLoading] = useState(Boolean(tenantId));
  const [invoicesLoading, setInvoicesLoading] = useState(false);
  const [hasLoadedInvoices, setHasLoadedInvoices] = useState(false);
  const [accountsError, setAccountsError] = useState("");
  const [accountsAttempt, setAccountsAttempt] = useState(0);
  const [notice, setNotice] = useState(() => new URLSearchParams(window.location.search).get("checkout") === "success"
    ? "You are back from Stripe. Your payment shows as pending until Stripe confirms it with us."
    : "");
  const [error, setError] = useState("");
  const checkoutIntentRef = useRef<{ fingerprint: string; requestKey: string } | null>(null);
  const checkoutInFlightRef = useRef(false);
  // UX-05: "Pay fees" says which child and instalment it was pressed for. This only preselects; the
  // accounts come from the server, which also checks every payment.
  const [linkedStudentId] = useState(() => new URLSearchParams(window.location.search).get("student") || "");
  const linkedInstalmentRef = useRef(new URLSearchParams(window.location.search).get("instalment") || "");

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    setAccountsLoading(true);
    void api.get<FeeAccountOption[]>(`/tenants/${tenantId}/me/student-fee-accounts`)
      .then((response) => {
        if (!active) return;
        setAccounts(response.data);
        setAccountsError("");
        // A link for a child we cannot find selects nobody, so a different child is never opened by mistake.
        const preselected = linkedStudentId
          ? response.data.find((account) => account.studentProfileId === linkedStudentId)
          : response.data.length === 1 ? response.data[0] : undefined;
        if (preselected) setAccountId((current) => current || preselected.accountId);
      })
      .catch(() => { if (active) setAccountsError("We could not load your fee accounts. Check your connection and try again."); })
      .finally(() => { if (active) setAccountsLoading(false); });
    return () => { active = false; };
  }, [tenantId, accountsAttempt, linkedStudentId]);

  const latestAccountRef = useRef(accountId);
  useEffect(() => { latestAccountRef.current = accountId; }, [accountId]);

  const loadInvoices = useCallback(async () => {
    if (!tenantId || !accountId.trim()) return;
    const requestedAccount = accountId;
    setInvoicesLoading(true);
    try {
      const response = await api.get<Invoice[]>(`/tenants/${tenantId}/student-fee-accounts/${accountId.trim()}/invoices`);
      if (latestAccountRef.current !== requestedAccount) return; // FE-UX-007: account changed while loading
      setInvoices(response.data);
      setHasLoadedInvoices(true);
      const linkedInstalment = linkedInstalmentRef.current;
      linkedInstalmentRef.current = "";
      setSelected((current) => [...new Set(linkedInstalment ? [...current, linkedInstalment] : current)]
        .filter((id) => response.data.some((invoice) => invoice.invoiceId === id && canPayInvoice(invoice))));
      setError("");
    } catch {
      if (latestAccountRef.current !== requestedAccount) return;
      setInvoices([]);
      setSelected([]);
      setHasLoadedInvoices(false);
      setError("We could not load the invoices for this fee account. Check the account and try again.");
    } finally {
      if (latestAccountRef.current === requestedAccount) setInvoicesLoading(false);
    }
  }, [tenantId, accountId]);

  // A student chosen from the list loads straight away. A typed reference waits for Refresh, so a
  // half-typed one is never looked up.
  const accountIsListed = accounts.some((account) => account.accountId === accountId);
  useEffect(() => { if (accountIsListed) void Promise.resolve().then(loadInvoices); }, [accountIsListed, loadInvoices]);

  const payable = useMemo(() => invoices.filter((invoice) => selected.includes(invoice.invoiceId) && invoice.outstandingAmount > 0), [invoices, selected]);
  const total = payable.reduce((sum, invoice) => sum + Number(invoice.outstandingAmount), 0);
  const money = (value: number) => new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(value);

  function toggle(id: string) {
    setSelected((current) => current.includes(id) ? current.filter((item) => item !== id) : [...current, id]);
  }

  function chooseAccount(value: string) {
    setAccountId(value);
    setInvoices([]);
    setSelected([]);
    setHasLoadedInvoices(false);
    setInvoicesLoading(false);
    linkedInstalmentRef.current = "";
    setError("");
  }

  async function startCheckout() {
    if (!tenantId || !accountId.trim() || payable.length === 0 || checkoutInFlightRef.current) return;
    checkoutInFlightRef.current = true;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const installmentIds = payable.map((invoice) => invoice.studentInstallmentId || invoice.invoiceId).sort();
      const fingerprint = [accountId.trim(), provider, ...installmentIds].join("|");
      const requestKey = checkoutIntentRef.current?.fingerprint === fingerprint
        ? checkoutIntentRef.current.requestKey
        : crypto.randomUUID();
      checkoutIntentRef.current = { fingerprint, requestKey };
      const response = await api.post<CheckoutSession & { checkoutUrl?: string; status?: string }>(`/tenants/${tenantId}/payments/checkout`, {
        studentFeeAccountId: accountId.trim(), installmentIds, provider, requestKey,
      });
      if (response.data.status && response.data.status !== "PENDING") {
        checkoutIntentRef.current = null;
        setNotice(`This payment attempt is already marked ${response.data.status.toLowerCase()}.`);
        void loadInvoices();
      } else {
        setSession(response.data);
      }
    } catch (err) {
      setError(notify.formError(err, "Unable to start checkout. Refresh the invoices and try again."));
    } finally {
      checkoutInFlightRef.current = false;
      setBusy(false);
    }
  }

  function paymentSubmitted() {
    checkoutIntentRef.current = null;
    if (session) setReceiptPaymentId(session.paymentId);
    setSession(null);
    setNotice("Payment submitted. The account updates once the payment provider confirms it with us.");
    setSelected([]);
    void loadInvoices();
  }

  async function loadReceipt() {
    if (!tenantId || !receiptPaymentId.trim()) return;
    setError("");
    try {
      const response = await api.get<FeeReceiptDetails>(`/tenants/${tenantId}/payments/${receiptPaymentId}/receipt`);
      setReceipt(response.data);
    } catch {
      setReceipt(null);
      setError("This receipt is not ready yet. Wait for the payment confirmation, then try again.");
    }
  }

  const allSettled = invoices.length > 0 && invoices.every((invoice) => Number(invoice.outstandingAmount) <= 0);

  return (
    <div className="app-page">
      <PageHeader
        title="Fee payment portal"
        description="Choose the instalments you want to pay and pay the exact amount due through a secure payment gateway. You can also get the receipt for a payment you have made."
      />
      {accountsError && (
        <ErrorState
          title="Your fee accounts did not load"
          message={accountsError}
          action={<Button variant="secondary" size="sm" onClick={() => setAccountsAttempt((n) => n + 1)}>Try again</Button>}
        />
      )}
      {error && <Notice tone="danger">{error}</Notice>}
      {notice && <Notice tone="success">{notice}</Notice>}
      <Panel title="Fee account" description="Pick the student whose fees you want to pay.">
        {accountsLoading ? (
          <SkeletonCard><SkeletonText height="2.5rem" width="60%" /></SkeletonCard>
        ) : (
          <div className="app-form-grid fee-portal__account">
            {accounts.length > 0 ? (
              <SelectField id="payment-fee-account" label="Student" value={accountId} onChange={(e) => chooseAccount(e.target.value)}>
                <option value="">Choose a student</option>
                {accounts.map((account) => <option key={account.accountId} value={account.accountId}>{account.studentName} · {account.institutionName}</option>)}
              </SelectField>
            ) : seesLedger ? (
              <TextField id="payment-fee-account-reference" label="Fee account reference" value={accountId}
                onChange={(e) => chooseAccount(e.target.value)}
                hint="No fee accounts are linked to this login. Staff can paste the reference from the student record." />
            ) : !accountsError ? (
              <p className="app-hint">No fee account is linked to you yet. It appears here after the school gives your child a fee structure. Only the main parent can see it. Ask the school office.</p>
            ) : null}
            <div className="fee-portal__refresh">
              <Button variant="secondary" disabled={invoicesLoading || !accountId.trim()} busy={invoicesLoading} onClick={() => void loadInvoices()}>Refresh</Button>
              {!accountId.trim() && <p className="eds-field__hint">Choose a fee account first.</p>}
            </div>
          </div>
        )}
      </Panel>
      <Panel title="Outstanding instalments">
        {invoicesLoading ? (
          <div role="status" aria-label="Loading instalments"><SkeletonText lines={3} height="2rem" /></div>
        ) : invoices.length > 0 ? (
          <>
            <ul className="fee-portal__list">
              {invoices.map((invoice) => {
                const due = Number(invoice.outstandingAmount);
                const canPay = canPayInvoice(invoice);
                return (
                  <li key={invoice.invoiceId}>
                    <label className="fee-portal__row" data-disabled={!canPay || undefined}>
                      <input type="checkbox" disabled={!canPay} checked={selected.includes(invoice.invoiceId)} onChange={() => toggle(invoice.invoiceId)} />
                      <span className="fee-portal__row-main">
                        <span className="fee-portal__row-title">Installment #{invoice.installmentNumber}</span>
                        <span className="fee-portal__row-meta">Due {formatDay(invoice.dueDate)} <StatusBadge value={invoice.status} /></span>
                      </span>
                      <span className="fee-portal__amount">{money(due)}</span>
                    </label>
                  </li>
                );
              })}
            </ul>
            {allSettled && <Notice tone="success">There are no outstanding instalments. This fee account is up to date.</Notice>}
          </>
        ) : !error ? (
          <EmptyState
            icon="file-text"
            title={hasLoadedInvoices ? "No invoices for this account" : "No instalments to show yet"}
            description={hasLoadedInvoices ? "No invoices were found for this fee account." : accounts.length > 0 || !seesLedger ? "Choose a student to see their instalments." : "Enter a fee account reference and select Refresh to load its instalments."}
          />
        ) : null}
      </Panel>
      {invoices.length > 0 && (
        <Panel title="Pay now">
          <div className="fee-portal__pay">
            <SelectField id="payment-provider" label="Payment provider" value={provider} onChange={(e) => setProvider(e.target.value as Provider)}>
              <option value="RAZORPAY">Razorpay</option>
              <option value="STRIPE">Stripe</option>
            </SelectField>
            <div className="fee-portal__total">
              <p>Selected amount</p>
              <p className="fee-portal__total-value">{money(total)}</p>
            </div>
          </div>
          <Button block size="lg" busy={busy} disabled={payable.length === 0} onClick={() => void startCheckout()}>
            {busy ? "Creating secure checkout…" : `Continue to payment · ${money(total)}`}
          </Button>
          {payable.length === 0 && !busy && <p className="eds-field__hint">Select at least one instalment to continue.</p>}
        </Panel>
      )}
      {tenantId && accountIsListed && <PaymentHistory tenantId={tenantId} accountId={accountId} />}
      <Panel title="Get an issued receipt" description="Only needed if you have a payment reference. Your past payments are listed above.">
        <div className="fee-portal__receipt">
          <TextField id="payment-receipt-reference" label="Payment reference" value={receiptPaymentId} onChange={(e) => setReceiptPaymentId(e.target.value)} />
          <div className="fee-portal__refresh">
            <Button variant="secondary" disabled={!receiptPaymentId.trim()} onClick={() => void loadReceipt()}>Load receipt</Button>
          </div>
        </div>
      </Panel>
      {receipt && <PrintableFeeReceipt receipt={receipt} />}
      {session && <RazorpayCheckoutModal session={session} onClose={() => setSession(null)} onSubmitted={paymentSubmitted} />}
    </div>
  );
}
