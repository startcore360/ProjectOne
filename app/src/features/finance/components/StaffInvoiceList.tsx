import { useCallback, useEffect, useState, type FormEvent } from "react";
import api from "../../../services/axios";
import { Button, DataTable, Notice, Panel, TextField } from "../../../design-system/components";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";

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
const statusLabel = (value: string) => value.charAt(0) + value.slice(1).toLowerCase().replaceAll("_", " ");

/** Fee invoices of every student in one institution, for staff who may see the ledger. */
export default function StaffInvoiceList({ tenantId }: { tenantId: string }) {
  const activeInstitutionId = useActiveInstitutionId();
  const [chosenInstitutionId, setChosenInstitutionId] = useState("");
  const institutionId = chosenInstitutionId || activeInstitutionId;
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [search, setSearch] = useState("");
  const [term, setTerm] = useState("");
  const [rows, setRows] = useState<StaffInvoice[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (activeInstitutionId) return undefined;
    let active = true;
    institutionService.listInstitutions(tenantId)
      .then((res) => { if (active) setInstitutions(res?.items ?? []); })
      .catch(() => { if (active) setError("Institutions could not be loaded. Check your access and retry."); });
    return () => { active = false; };
  }, [tenantId, activeInstitutionId]);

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
      setError("Unable to retrieve invoices. Check your access permissions and retry.");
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
      <form className="app-form-grid" onSubmit={submit}>
        {!activeInstitutionId && (
          <InstitutionPicker id="invoice-institution" institutions={institutions} value={chosenInstitutionId} onChange={setChosenInstitutionId} />
        )}
        <TextField id="invoice-search" label="Student name or ID" value={search} onChange={(e) => setSearch(e.target.value)} />
        <div className="app-inline-actions" style={{ alignSelf: "center" }}>
          <Button type="submit" busy={loading} disabled={!institutionId}>Search</Button>
        </div>
      </form>
      {error ? (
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
                <td>{row.dueDate}</td>
                <td>{money(row.netDue)}</td>
                <td>{money(row.paidAmount)}</td>
                <td><strong>{money(row.outstandingAmount)}</strong></td>
                <td>{statusLabel(row.status)}</td>
              </tr>
            ))}
          </DataTable>
          {rows.length >= 500 && <div className="app-panel__body"><Notice tone="info">Showing the first 500 invoices. Search by student to narrow the list.</Notice></div>}
        </>
      )}
    </Panel>
  );
}
