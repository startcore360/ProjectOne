import { useState, type FormEvent } from "react";
import { Button, DateField, ErrorState, Form, Notice, PageHeader, Panel, TextField } from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import LoadProblem from "../components/LoadProblem";
import MyReceipts from "../components/MyReceipts";
import ReceiptDialog from "../components/ReceiptDialog";
import ReceiptTable from "../components/ReceiptTable";
import type { ReceiptRow } from "../lib/feeAccount";
import { useFeeData } from "../lib/useFeeData";

/** Find a fee receipt again, and print or save it. Staff see one institution; students and parents see their own. */
export default function ReceiptsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const userType = useAppSelector((state) => state.auth.user?.userType);
  const actions = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions);
  const can = (action: string) => actions?.includes(action) === true;
  // Students and parents hold "download a receipt" too, for their own receipts only. The server checks the same.
  const family = userType === "STUDENT" || userType === "GUARDIAN" || can("FEE_VIEW_OWN");
  const staff = can("LEDGER_VIEW") || (can("RECEIPT_DOWNLOAD") && !family);

  return (
    <div className="app-page">
      <PageHeader title="Receipts" description={staff
        ? "Find the receipt of a payment, open it again, and print or save it."
        : "Open the receipts of your payments again, and print or save them."} />
      {staff ? <StaffReceipts tenantId={tenantId} /> : <MyReceipts tenantId={tenantId} />}
    </div>
  );
}

const NO_FILTER = { q: "", from: "", to: "" };

function StaffReceipts({ tenantId }: { tenantId: string }) {
  const activeInstitutionId = useActiveInstitutionId();
  const [chosenInstitutionId, setChosenInstitutionId] = useState("");
  const institutionId = chosenInstitutionId || activeInstitutionId;
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenantId, { enabled: !activeInstitutionId });
  const [typed, setTyped] = useState(NO_FILTER);
  const [used, setUsed] = useState(NO_FILTER);
  const [paymentId, setPaymentId] = useState("");
  const { data, loading, busy, error, reload } = useFeeData<ReceiptRow[]>(
    tenantId && institutionId ? `/tenants/${tenantId}/fee-receipts` : null,
    { institutionId, q: used.q || undefined, from: used.from || undefined, to: used.to || undefined });
  const datesWrong = Boolean(typed.from && typed.to && typed.from > typed.to);
  const filtered = Boolean(used.q || used.from || used.to);

  function submit(event: FormEvent) {
    event.preventDefault();
    if (datesWrong) return;
    const next = { ...typed, q: typed.q.trim() };
    if (JSON.stringify(next) === JSON.stringify(used)) reload();
    else setUsed(next);
  }

  return (
    <Panel title="Find a receipt" description="Search by student or receipt number, or choose the days of the payment.">
      <Form className="app-filter-bar" onSubmit={submit}>
        {!activeInstitutionId && (
          <InstitutionPicker id="receipt-institution" institutions={institutions} value={chosenInstitutionId} onChange={setChosenInstitutionId} />
        )}
        <TextField id="receipt-search" label="Student or receipt number" value={typed.q} onChange={(e) => setTyped({ ...typed, q: e.target.value })} />
        <DateField id="receipt-from" label="Paid from" value={typed.from} onChange={(e) => setTyped({ ...typed, from: e.target.value })} />
        <DateField id="receipt-to" label="Paid until" value={typed.to} onChange={(e) => setTyped({ ...typed, to: e.target.value })} />
        <Button type="submit" busy={busy} disabled={!institutionId || datesWrong}>Search</Button>
        {!institutionId && <p className="eds-field__hint">Choose an institution to see its receipts.</p>}
      </Form>
      {datesWrong && <Notice tone="warning">&quot;Paid until&quot; must be the same day as &quot;Paid from&quot; or later.</Notice>}
      {institutionsError ? (
        <div className="app-panel__body">
          <ErrorState title="Institutions did not load" message={getApiErrorMessage(institutionsError)}
            action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
        </div>
      ) : error ? (
        <div className="app-panel__body"><LoadProblem title="The receipts did not load" error={error} onRetry={reload} /></div>
      ) : (
        <ReceiptTable rows={data} loading={loading} onOpen={setPaymentId}
          emptyMessage={!institutionId ? "Choose an institution to see its receipts."
            : filtered ? "No receipt matches. Check the name, the number and the dates."
              : "No receipts yet. A receipt is made when a payment is recorded."} />
      )}
      {(data?.length ?? 0) >= 200 && <div className="app-panel__body"><Notice tone="info">Showing the newest 200 receipts. Search or choose dates to narrow the list.</Notice></div>}
      {paymentId && <ReceiptDialog tenantId={tenantId} paymentId={paymentId} onClose={() => setPaymentId("")} />}
    </Panel>
  );
}
