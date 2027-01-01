import { useCallback, useEffect, useState, type FormEvent } from "react";
import api from "../../../services/axios";
import { Form, Button, DataTable, ErrorState, Notice, Panel, TextField, StatusBadge } from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { formatDay } from "../../../utils/dateUtils";

type StaffInvoice = {
  invoiceId: string;
  studentName: string;
  studentCode: string;
  installmentNumber: number;
  dueDate: string;
  netDue: number;
  paidAmount: number;
  outstandingAmount: number;
  status: string;
};

const money = (value: number) => new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(Number(value || 0));

/** Fee invoices of every student in one institution, for staff who may see the ledger. */
export default function StaffInvoiceList({ tenantId }: { tenantId: string }) {
  const activeInstitutionId = useActiveInstitutionId();
  const [chosenInstitutionId, setChosenInstitutionId] = useState("");
  const institutionId = chosenInstitutionId || activeInstitutionId;
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenantId, { enabled: !activeInstitutionId });
  const [search, setSearch] = useState("");
  const [term, setTerm] = useState("");
  const [rows, setRows] = useState<StaffInvoice[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    if (!institutionId) return;
    setLoading(true);
    setError("");
    try {
      const response = await api.get<StaffInvoice[]>(`/tenants/${tenantId}/fee-invoices`, {
        params: { institutionId, q: term || undefined },
      });
      setRows(response.data);
    } catch {
      setRows([]);
      setError("We could not load the invoices. Check your access and try again.");
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId, term]);

  useEffect(() => { void load(); }, [load]);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (term === search.trim()) void load();
    else setTerm(search.trim());
  }

  return (
    <Panel title="Student invoices" description="Invoices are created when an approved fee structure is assigned to students on the Fee structures screen.">
      <Form className="app-filter-bar" onSubmit={submit}>
        {!activeInstitutionId && (
          <InstitutionPicker id="invoice-institution" institutions={institutions} value={chosenInstitutionId} onChange={setChosenInstitutionId} />
        )}
        <TextField id="invoice-search" label="Student name or ID" value={search} onChange={(e) => setSearch(e.target.value)} />
        <Button type="submit" busy={loading} disabled={!institutionId}>Search</Button>
        {!institutionId && <p className="eds-field__hint">Choose an institution to search.</p>}
      </Form>
      {institutionsError ? (
        <div className="app-panel__body">
          <ErrorState title="Institutions did not load" message={getApiErrorMessage(institutionsError)}
            action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
        </div>
      ) : error ? (
        <div className="app-panel__body"><Notice tone="danger">{error}</Notice></div>
      ) : (
        <>
          <DataTable
            headers={["Student", "Instalment", "Due date", "Net due", "Paid", "Outstanding", "Status"]}
            loading={loading}
            loadingLabel="Loading invoices"
            empty={rows.length === 0}
            emptyMessage={institutionId ? "No invoices found. Assign an approved fee structure to students to create them." : "Choose an institution to see invoices."}
          >
            {rows.map((row) => (
              <tr key={row.invoiceId}>
                <td>{row.studentName} · {row.studentCode}</td>
                <td>#{row.installmentNumber}</td>
                <td>{formatDay(row.dueDate)}</td>
                <td>{money(row.netDue)}</td>
                <td>{money(row.paidAmount)}</td>
                <td><strong>{money(row.outstandingAmount)}</strong></td>
                <td><StatusBadge value={row.status} /></td>
              </tr>
            ))}
          </DataTable>
          {rows.length >= 500 && <div className="app-panel__body"><Notice tone="info">Showing the first 500 invoices. Search by student to narrow the list.</Notice></div>}
        </>
      )}
    </Panel>
  );
}
