import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { Form, Button, DataTable, ErrorState, Notice, Panel, TextField, StatusBadge } from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { formatDay } from "../../../utils/dateUtils";
import { money } from "../lib/feeText";
import { useFeeData } from "../lib/useFeeData";
import LoadProblem from "./LoadProblem";
import ReceiptDialog from "./ReceiptDialog";

type StaffInvoice = {
  invoiceId: string;
  studentFeeAccountId: string;
  studentName: string;
  studentCode: string;
  installmentNumber: number;
  dueDate: string;
  netDue: number;
  paidAmount: number;
  outstandingAmount: number;
  status: string;
  libraryFine?: boolean;
  /** The payment whose receipt covers this instalment; empty when it was not paid. */
  receiptPaymentId?: string | null;
};

/** Fee invoices of every student in one institution, for staff who may see the ledger. */
export default function StaffInvoiceList({ tenantId }: { tenantId: string }) {
  const activeInstitutionId = useActiveInstitutionId();
  const [chosenInstitutionId, setChosenInstitutionId] = useState("");
  const institutionId = chosenInstitutionId || activeInstitutionId;
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenantId, { enabled: !activeInstitutionId });
  const [search, setSearch] = useState("");
  const [term, setTerm] = useState("");
  const [receiptPaymentId, setReceiptPaymentId] = useState("");
  const { data, loading, busy, error, reload } = useFeeData<StaffInvoice[]>(
    institutionId ? `/tenants/${tenantId}/fee-invoices` : null, { institutionId, q: term || undefined });
  const rows = data ?? [];

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (term === search.trim()) reload();
    else setTerm(search.trim());
  }

  return (
    <Panel title="Student invoices" description="Invoices are created when an approved fee structure is assigned to students on the Fee structures screen.">
      <Form className="app-filter-bar" onSubmit={submit}>
        {!activeInstitutionId && (
          <InstitutionPicker id="invoice-institution" institutions={institutions} value={chosenInstitutionId} onChange={setChosenInstitutionId} />
        )}
        <TextField id="invoice-search" label="Student name or ID" value={search} onChange={(e) => setSearch(e.target.value)} />
        <Button type="submit" busy={busy} disabled={!institutionId}>Search</Button>
        {!institutionId && <p className="eds-field__hint">Choose an institution to search.</p>}
      </Form>
      {institutionsError ? (
        <div className="app-panel__body">
          <ErrorState title="Institutions did not load" message={getApiErrorMessage(institutionsError)}
            action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
        </div>
      ) : error ? (
        <div className="app-panel__body"><LoadProblem title="The invoices did not load" error={error} onRetry={reload} /></div>
      ) : (
        <>
          <DataTable
            headers={["Student", "Instalment", "Due date", "Net due", "Paid", "Outstanding", "Status", "Action"]}
            loading={loading}
            loadingLabel="Loading invoices"
            empty={rows.length === 0}
            emptyMessage={institutionId ? "No invoices found. Assign an approved fee structure to students to create them." : "Choose an institution to see invoices."}
          >
            {rows.map((row) => (
              <tr key={row.invoiceId}>
                <td>{row.studentName} · {row.studentCode}</td>
                <td>#{row.installmentNumber}{row.libraryFine ? " (library fine)" : ""}</td>
                <td>{formatDay(row.dueDate)}</td>
                <td>{money(row.netDue)}</td>
                <td>{money(row.paidAmount)}</td>
                <td><strong>{money(row.outstandingAmount)}</strong></td>
                <td><StatusBadge value={row.status} /></td>
                <td>
                  <div className="app-inline-actions">
                    <Link className="app-link" to={`/finance/accounts?account=${row.studentFeeAccountId}`} aria-label={`See the account of ${row.studentName}`}>See account</Link>
                    {row.receiptPaymentId && (
                      <Button size="sm" variant="secondary" aria-label={`View the receipt of ${row.studentName}, instalment ${row.installmentNumber}`}
                        onClick={() => setReceiptPaymentId(row.receiptPaymentId!)}>View receipt</Button>
                    )}
                  </div>
                </td>
              </tr>
            ))}
          </DataTable>
          {rows.length >= 500 && <div className="app-panel__body"><Notice tone="info">Showing the first 500 invoices. Search by student to narrow the list.</Notice></div>}
        </>
      )}
      {receiptPaymentId && <ReceiptDialog tenantId={tenantId} paymentId={receiptPaymentId} onClose={() => setReceiptPaymentId("")} />}
    </Panel>
  );
}
