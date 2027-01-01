import { useCallback, useState } from "react";
import { Button, DataTable, EmptyState, ErrorState, Panel, PermissionDeniedState, SearchBox, SkeletonTable, StatusBadge } from "../../../design-system/components";
import { useDebounce } from "../../../hooks";
import { formatDay } from "../../../utils/dateUtils";
import { useLoad } from "../../leave/hooks/useLoad";
import { lateFeeService, type LateFeeItem } from "../api/lateFeeService";
import { money } from "../lib/feeText";
import { AskLateFeeWaiverDialog } from "./AskLateFeeWaiverDialog";

/** The most rows the server sends. */
const LIMIT = 500;

export function LateFeeFinesPanel({ tenantId, institutionId, canAsk }: { tenantId: string; institutionId: string; canAsk: boolean }) {
  const [search, setSearch] = useState("");
  const [asking, setAsking] = useState<LateFeeItem | null>(null);
  const term = useDebounce(search.trim(), 300);
  const load = useCallback(() => lateFeeService.fines(tenantId, institutionId, term), [tenantId, institutionId, term]);
  const { data, loading, denied, error, reload } = useLoad(load);

  if (denied) return <PermissionDeniedState details={denied} />;
  const headers = ["Student", "Instalment", "Late fee", "Left to pay", canAsk ? "Waiver" : "Status"];

  function waiver(row: LateFeeItem) {
    if (row.waitingAmount) {
      return <>
        <StatusBadge value="REQUESTED" label="Waiting for approval" />
        {row.waitingAmount < row.fineAmount && <p className="app-card__meta">{money(row.waitingAmount)} of it was asked</p>}
      </>;
    }
    if (row.fineAmount <= 0) return <StatusBadge value="APPROVED" label="Waived" />;
    if (!canAsk) return "Charged";
    return <Button size="sm" variant="secondary" aria-label={`Ask to waive the late fee of ${row.studentName}, instalment ${row.installmentNumber}`}
      onClick={() => setAsking(row)}>Ask to waive</Button>;
  }

  return (
    <Panel title="Unpaid fees with a late fee" description="Late fees are added every night.">
      <div className="app-filter-bar">
        <SearchBox value={search} onChange={setSearch} label="Find a student" placeholder="Name or code" />
      </div>
      {error ? <ErrorState title="The list could not be loaded" message={error} action={<Button variant="secondary" onClick={reload}>Try again</Button>} />
        : !data || (loading && data.length === 0) ? <SkeletonTable columns={headers.length} rows={5} />
        : data.length === 0 ? <EmptyState icon="check-circle" title={term ? "No student found" : "No late fees"}
            description={term ? "No unpaid fee with a late fee matches this search." : "No unpaid fee has a late fee right now."} />
        : <>
            <DataTable headers={headers} ariaLabel="Unpaid fees with a late fee">
              {data.map((row) => <tr key={row.studentInstallmentId}>
                <td><strong>{row.studentName}</strong><p className="app-card__meta">{row.studentCode}</p></td>
                <td>#{row.installmentNumber}<p className="app-card__meta">Due {formatDay(row.dueDate)}</p></td>
                <td>{money(row.fineAmount)}{Number(row.waivedAmount) > 0 && <p className="app-card__meta">{money(row.waivedAmount)} waived</p>}</td>
                <td>{money(row.outstandingAmount)}</td>
                <td>{waiver(row)}</td>
              </tr>)}
            </DataTable>
            {data.length === LIMIT && <p className="eds-field__hint">Only the oldest {LIMIT} are shown. Search for a student to find others.</p>}
          </>}
      {asking && <AskLateFeeWaiverDialog open onClose={() => setAsking(null)} tenantId={tenantId} studentInstallmentId={asking.studentInstallmentId}
        studentName={asking.studentName} fineAmount={asking.fineAmount} onSaved={reload} />}
    </Panel>
  );
}
