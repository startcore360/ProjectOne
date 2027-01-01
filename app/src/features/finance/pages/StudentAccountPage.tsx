import { useEffect, useState, type FormEvent } from "react";
import { useSearchParams } from "react-router-dom";
import {
  Badge, Button, DataTable, EmptyState, ErrorState, Form, MetricCard, Notice, PageHeader, Panel, SkeletonCard, SkeletonText, TextField,
} from "../../../design-system/components";
import { useFeedback, useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { formatDay } from "../../../utils/dateUtils";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import AskDiscountDialog from "../components/AskDiscountDialog";
import { AskLateFeeWaiverDialog } from "../components/AskLateFeeWaiverDialog";
import LoadProblem from "../components/LoadProblem";
import MyAccountPicker from "../components/MyAccountPicker";
import ReceiptDialog from "../components/ReceiptDialog";
import {
  invoiceState, isOpenInvoice, lateFineOf, lineText,
  type AccountInvoice, type FeeAccountFound, type MyFeeAccount, type StudentAccount,
} from "../lib/feeAccount";
import { money } from "../lib/feeText";
import { useFeeData } from "../lib/useFeeData";

/** One student's fees on one page: what is still to pay, every instalment, and every line of the account. */
export default function StudentAccountPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const seesEveryone = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions?.includes("LEDGER_VIEW") === true);
  const [params, setParams] = useSearchParams();
  const accountId = params.get("account") ?? "";
  const open = (id: string) => setParams(id ? { account: id } : {});

  return (
    <div className="app-page">
      <PageHeader
        title="Student account"
        description={seesEveryone
          ? "Find a student and see what was charged, what was reduced or paid, and what is still to pay."
          : "See what was charged, what was reduced or paid, and what is still to pay."}
      />
      {seesEveryone
        ? (accountId
            ? <div><Button variant="secondary" size="sm" onClick={() => open("")}>Find another student</Button></div>
            : <FindStudent tenantId={tenantId} onOpen={open} />)
        : <ChooseMine tenantId={tenantId} accountId={accountId} onOpen={open} />}
      {accountId && tenantId && <AccountView key={accountId} tenantId={tenantId} accountId={accountId} />}
    </div>
  );
}

function FindStudent({ tenantId, onOpen }: { tenantId: string; onOpen: (accountId: string) => void }) {
  const activeInstitutionId = useActiveInstitutionId();
  const [chosenInstitutionId, setChosenInstitutionId] = useState("");
  const institutionId = chosenInstitutionId || activeInstitutionId;
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenantId, { enabled: !activeInstitutionId });
  const [search, setSearch] = useState("");
  const [term, setTerm] = useState("");
  const { data: found, loading, busy, error, reload } = useFeeData<FeeAccountFound[]>(
    institutionId && term ? `/tenants/${tenantId}/student-fee-accounts` : null, { institutionId, q: term });

  function submit(event: FormEvent) {
    event.preventDefault();
    if (term === search.trim()) reload();
    else setTerm(search.trim());
  }

  return (
    <Panel title="Find the student" description="Search by name or admission number.">
      <Form className="app-filter-bar" onSubmit={submit}>
        {!activeInstitutionId && (
          <InstitutionPicker id="account-institution" institutions={institutions} value={chosenInstitutionId} onChange={setChosenInstitutionId} />
        )}
        <TextField id="account-search" label="Student name or admission number" value={search} onChange={(e) => setSearch(e.target.value)} />
        <Button type="submit" busy={busy} disabled={!institutionId || !search.trim()}>Search</Button>
        {!institutionId && <p className="eds-field__hint">Choose an institution to search.</p>}
      </Form>
      {institutionsError ? (
        <div className="app-panel__body">
          <ErrorState title="Institutions did not load" message={getApiErrorMessage(institutionsError)}
            action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
        </div>
      ) : error ? (
        <div className="app-panel__body"><LoadProblem title="The search did not work" error={error} onRetry={reload} /></div>
      ) : (loading || found) ? (
        <>
          <DataTable headers={["Student", "Admission number", "Still to pay", "Action"]} ariaLabel="Students found"
            loading={loading} loadingLabel="Searching students" loadingRows={3}
            empty={!found?.length} emptyMessage="No student with this name or number has a fee account. Check the spelling first.">
            {found?.map((row) => (
              <tr key={row.accountId}>
                <td>{row.studentName}</td>
                <td>{row.studentCode}</td>
                <td>{money(row.stillToPay)}</td>
                <td><Button size="sm" variant="secondary" aria-label={`Open the account of ${row.studentName}`} onClick={() => onOpen(row.accountId)}>Open account</Button></td>
              </tr>
            ))}
          </DataTable>
          {(found?.length ?? 0) >= 50 && <div className="app-panel__body"><Notice tone="info">Showing the first 50 students. Type more of the name to narrow the list.</Notice></div>}
        </>
      ) : null}
    </Panel>
  );
}

function ChooseMine({ tenantId, accountId, onOpen }: { tenantId: string; accountId: string; onOpen: (accountId: string) => void }) {
  const mine = useFeeData<MyFeeAccount[]>(tenantId ? `/tenants/${tenantId}/me/student-fee-accounts` : null);
  const only = mine.data?.length === 1 ? mine.data[0].accountId : "";
  useEffect(() => { if (only && !accountId) onOpen(only); }, [only, accountId, onOpen]);
  return (
    <Panel title="Student">
      <div className="app-panel__body">
        <MyAccountPicker id="my-account" accounts={mine.data} loading={mine.loading} error={mine.error} onRetry={mine.reload}
          value={accountId} onChange={onOpen} />
      </div>
    </Panel>
  );
}

function AccountView({ tenantId, accountId }: { tenantId: string; accountId: string }) {
  const notify = useFeedback();
  const mayAskDiscount = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions?.includes("CONCESSION_REQUEST") === true);
  const base = `/tenants/${tenantId}/student-fee-accounts/${accountId}`;
  const ledger = useFeeData<StudentAccount>(`${base}/ledger`);
  const invoices = useFeeData<AccountInvoice[]>(`${base}/invoices`);
  const [receiptPaymentId, setReceiptPaymentId] = useState("");
  const [discountFor, setDiscountFor] = useState<AccountInvoice | null>(null);
  const [waiverFor, setWaiverFor] = useState<AccountInvoice | null>(null);
  const mayAskWaiver = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions?.includes("LATE_FEE_WAIVER_REQUEST") === true);

  if (ledger.loading) {
    return <div role="status" aria-label="Loading the account"><SkeletonCard><SkeletonText lines={5} height="1.5rem" /></SkeletonCard></div>;
  }
  if (!ledger.data) return <LoadProblem title="The account did not load" error={ledger.error} onRetry={ledger.reload} />;

  const { account, balance, entries, libraryFines } = ledger.data;
  const closed = account.status !== "ACTIVE";
  const older = balance.olderFeesNotListed;
  // Newest first, so the latest payment is on the first page.
  const lines = [...entries].reverse();

  return (
    <>
      <Panel title={account.studentName} description={[account.studentCode, account.institutionName].filter(Boolean).join(" · ")}
        action={closed ? <Badge tone="neutral">Closed</Badge> : undefined}>
        <div className="app-panel__body">
          <div className="kpi-grid">
            <MetricCard label="Still to pay" value={money(balance.stillToPay)} icon="wallet" context="All unpaid instalments" />
            <MetricCard label="Overdue" value={money(balance.overdue)} icon="clock" context="The due date has passed" />
            <MetricCard label="Paid extra" value={money(balance.creditBalance)} icon="check-circle" context="Kept for the next fee" />
          </div>
        </div>
        {closed && <Notice tone="info">This account is closed. You can look at it, but nothing can be changed here.</Notice>}
      </Panel>

      <Panel title="Instalments" description="What each instalment costs, what was taken off, and what is still to pay.">
        {invoices.error ? (
          <div className="app-panel__body"><LoadProblem title="The instalments did not load" error={invoices.error} onRetry={invoices.reload} /></div>
        ) : (
          <DataTable headers={["Instalment", "Due date", "Fee", "Reduced", "Late fine", "Paid", "Still to pay", "Status", "Action"]}
            ariaLabel="Instalments" loading={invoices.loading} loadingLabel="Loading instalments" loadingRows={3}
            empty={!invoices.data?.length} emptyMessage="No fees were given to this student yet.">
            {invoices.data?.map((row) => {
              const state = invoiceState(row);
              const isOpen = isOpenInvoice(row);
              const receiptId = row.receiptPaymentId;
              const lateFine = lateFineOf(row);
              const canDiscount = mayAskDiscount && isOpen && !closed;
              const canWaive = mayAskWaiver && isOpen && !closed && lateFine > 0;
              return (
                <tr key={row.invoiceId}>
                  <td>{row.libraryFine ? `Library fine (${row.installmentNumber})` : row.installmentNumber}</td>
                  <td>{formatDay(row.dueDate)}</td>
                  <td>{money(row.baseAmount)}</td>
                  <td>{money(Number(row.concessionAmount) + Number(row.scholarshipAmount))}</td>
                  <td>{money(lateFine)}</td>
                  <td>{money(row.paidAmount)}</td>
                  <td><strong>{money(row.outstandingAmount)}</strong></td>
                  <td><Badge tone={state.tone}>{state.text}</Badge></td>
                  <td>
                    {(canDiscount || canWaive || receiptId) ? (
                      <div className="app-inline-actions">
                        {canDiscount && (
                          <Button size="sm" variant="secondary" aria-label={`Ask for a discount on instalment ${row.installmentNumber}`}
                            onClick={() => setDiscountFor(row)}>Ask for a discount</Button>
                        )}
                        {canWaive && (
                          <Button size="sm" variant="secondary" aria-label={`Ask to waive the late fine on instalment ${row.installmentNumber}`}
                            onClick={() => setWaiverFor(row)}>Ask to waive the fine</Button>
                        )}
                        {receiptId && (
                          <Button size="sm" variant="secondary" aria-label={`View the receipt of instalment ${row.installmentNumber}`}
                            onClick={() => setReceiptPaymentId(receiptId)}>View receipt</Button>
                        )}
                      </div>
                    ) : null}
                  </td>
                </tr>
              );
            })}
          </DataTable>
        )}
      </Panel>

      <Panel title="Account lines" description="Everything that was charged, reduced or paid. The newest line is first.">
        {older && (
          <Notice tone="info">
            Some fees of this student were given before the account started to list charges, so those charges are not in this list and
            no running balance is shown. &quot;Still to pay&quot; above and the instalments are complete.
          </Notice>
        )}
        {lines.length === 0 ? (
          <EmptyState icon="file-text" title="No lines yet" description="Charges, discounts and payments show here as soon as there are any." />
        ) : (
          <DataTable headers={["Date", "What", "Charged", "Reduced or paid", ...(older ? [] : ["Balance after"]), "Receipt"]} ariaLabel="Account lines">
            {lines.map((line) => (
              <tr key={line.ledgerEntryId}>
                <td>{formatDay(line.postingDate)}</td>
                <td>{lineText(line)}</td>
                <td>{line.direction === "DEBIT" ? money(line.amount) : "—"}</td>
                <td>{line.direction === "CREDIT" ? money(line.amount) : "—"}</td>
                {!older && <td>{balanceText(Number(line.runningBalance))}</td>}
                <td>
                  {line.paymentId && line.receiptLabel
                    ? line.receiptStatus === "ISSUED"
                      ? <Button size="sm" variant="secondary" aria-label={`Open receipt ${line.receiptLabel}`} onClick={() => setReceiptPaymentId(line.paymentId!)}>{line.receiptLabel}</Button>
                      : `${line.receiptLabel} (cancelled)`
                    : "—"}
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>

      {libraryFines.length > 0 && (
        <Panel title="Library fines" description="Fines for books returned late or lost.">
          <DataTable headers={["Book", "Book was due", "Fine", "Paid", "Waived", "Still to pay", "Where to pay"]} ariaLabel="Library fines">
            {libraryFines.map((fine) => (
              <tr key={fine.fineId}>
                <td>{fine.bookTitle || "Book"}</td>
                <td>{formatDay(fine.bookDueDate)}</td>
                <td>{money(fine.amount)}</td>
                <td>{money(fine.paidAmount)}</td>
                <td>{money(fine.waivedAmount)}</td>
                <td><strong>{money(fine.stillToPay)}</strong></td>
                <td>{fine.onFeeAccount ? "With the fees (see the instalments)" : "At the library"}</td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}

      {receiptPaymentId && <ReceiptDialog tenantId={tenantId} paymentId={receiptPaymentId} onClose={() => setReceiptPaymentId("")} />}
      {waiverFor && (
        <AskLateFeeWaiverDialog open tenantId={tenantId} studentInstallmentId={waiverFor.invoiceId} studentName={account.studentName}
          fineAmount={lateFineOf(waiverFor)} onClose={() => setWaiverFor(null)}
          onSaved={() => { ledger.reload(); invoices.reload(); }} />
      )}
      {discountFor && (
        <AskDiscountDialog tenantId={tenantId} accountId={accountId} studentInstallmentId={discountFor.invoiceId}
          installmentNumber={discountFor.installmentNumber} studentName={account.studentName} onClose={() => setDiscountFor(null)}
          onSaved={() => {
            setDiscountFor(null);
            notify.success("The discount was sent for approval. You can follow it under Discount requests.");
            ledger.reload();
            invoices.reload();
          }} />
      )}
    </>
  );
}

/** A minus balance means the student paid more than was charged. */
function balanceText(value: number) {
  return value < 0 ? `${money(-value)} extra` : money(value);
}
