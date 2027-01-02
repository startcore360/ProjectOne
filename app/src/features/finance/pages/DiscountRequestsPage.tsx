import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { Badge, Button, DataTable, ErrorState, Form, Notice, PageHeader, Panel, SelectField, TextField } from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { formatDay } from "../../../utils/dateUtils";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import LoadProblem from "../components/LoadProblem";
import { requestState, type DiscountRequest } from "../lib/feeAccount";
import { money } from "../lib/feeText";
import { useFeeData } from "../lib/useFeeData";

/** What happened to each discount that was asked for. Approving is done on the Approvals page. */
export default function DiscountRequestsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const actions = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions);
  const opensAccounts = actions?.includes("LEDGER_VIEW") === true;
  const asks = actions?.includes("CONCESSION_REQUEST") === true;
  const activeInstitutionId = useActiveInstitutionId();
  const [chosenInstitutionId, setChosenInstitutionId] = useState("");
  const institutionId = chosenInstitutionId || activeInstitutionId;
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenantId, { enabled: !activeInstitutionId });
  const [status, setStatus] = useState("");
  const [search, setSearch] = useState("");
  const [term, setTerm] = useState("");
  const { data, loading, busy, error, reload } = useFeeData<DiscountRequest[]>(
    tenantId && institutionId ? `/tenants/${tenantId}/concessions` : null,
    { institutionId, status: status || undefined, q: term || undefined });

  function submit(event: FormEvent) {
    event.preventDefault();
    if (term === search.trim()) reload();
    else setTerm(search.trim());
  }

  return (
    <div className="app-page">
      <PageHeader title="Discount requests" description="See every discount that was asked for, who has to approve it, and what was decided."
        actions={asks && opensAccounts ? <Link className="eds-button eds-button--primary" to="/finance/accounts">Ask for a discount</Link> : undefined} />
      <Panel title="Requests" description={asks
        ? "To ask for a discount, open the student's account and choose the instalment."
        : "To approve or reject a request, open Approvals."}>
        <Form className="app-filter-bar" onSubmit={submit}>
          {!activeInstitutionId && (
            <InstitutionPicker id="discount-institution" institutions={institutions} value={chosenInstitutionId} onChange={setChosenInstitutionId} />
          )}
          <TextField id="discount-search" label="Student name or admission number" value={search} onChange={(e) => setSearch(e.target.value)} />
          <SelectField id="discount-status" label="Show" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All requests</option>
            <option value="REQUESTED">Waiting for approval</option>
            <option value="APPLIED">Approved</option>
            <option value="REJECTED">Rejected</option>
          </SelectField>
          <Button type="submit" busy={busy} disabled={!institutionId}>Search</Button>
          {!institutionId && <p className="eds-field__hint">Choose an institution to see its requests.</p>}
        </Form>
        {institutionsError ? (
          <div className="app-panel__body">
            <ErrorState title="Institutions did not load" message={getApiErrorMessage(institutionsError)}
              action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
          </div>
        ) : error ? (
          <div className="app-panel__body"><LoadProblem title="The requests did not load" error={error} onRetry={reload} /></div>
        ) : (
          <DataTable headers={["Student", "For", "Discount", "Reason", "Asked", "Status", "Decision"]} ariaLabel="Discount requests"
            loading={loading} loadingLabel="Loading discount requests" empty={!data?.length}
            emptyMessage={!institutionId ? "Choose an institution to see its requests."
              : term || status ? "No request matches. Change the search or what to show." : "No discount was asked for yet."}>
            {data?.map((row) => {
              const state = requestState(row.status);
              return (
                <tr key={row.concessionId}>
                  <td>
                    {opensAccounts
                      ? <Link className="app-link" to={`/finance/accounts?account=${row.studentFeeAccountId}`}>{row.studentName}</Link>
                      : row.studentName} · {row.studentCode}
                  </td>
                  <td>{[row.feeItemName ?? "Fee", row.installmentNumber != null ? `instalment ${row.installmentNumber}` : ""].filter(Boolean).join(", ")}</td>
                  <td><strong>{money(row.amount)}</strong></td>
                  <td>{row.reason}</td>
                  <td>{formatDay(row.requestedAt)}{row.requestedByName ? `, ${row.requestedByName}` : ""}</td>
                  <td><Badge tone={state.tone}>{state.text}</Badge></td>
                  <td>{decisionText(row)}</td>
                </tr>
              );
            })}
          </DataTable>
        )}
        {(data?.length ?? 0) >= 200 && <div className="app-panel__body"><Notice tone="info">Showing the newest 200 requests. Search to narrow the list.</Notice></div>}
      </Panel>
    </div>
  );
}

function decisionText(row: DiscountRequest): string {
  if (row.status === "REQUESTED") {
    // The approval will refuse it, so say so before somebody waits for it.
    if (row.installmentStatus && row.installmentStatus !== "UNPAID") {
      return "This instalment was paid or cancelled after the request, so the discount can no longer be given.";
    }
    return row.waitingFor ? `Waiting for ${row.waitingFor}` : "Waiting for approval";
  }
  const who = row.decidedByName ? `${row.decidedByName}, ${formatDay(row.decidedAt)}` : row.decidedAt ? formatDay(row.decidedAt) : "—";
  return row.rejectReason ? `${who}: ${row.rejectReason}` : who;
}
