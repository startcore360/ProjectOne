import { useCallback } from "react";
import { Button, DataTable, EmptyState, ErrorState, Panel, PermissionDeniedState, SkeletonTable, StatusBadge } from "../../../design-system/components";
import { formatDateTime, formatDay } from "../../../utils/dateUtils";
import { useLoad } from "../../leave/hooks/useLoad";
import { lateFeeService } from "../api/lateFeeService";
import { money } from "../lib/feeText";

const LABEL = { REQUESTED: "Waiting for approval", APPROVED: "Approved", REJECTED: "Rejected", CANCELLED: "Withdrawn" } as const;

export function LateFeeWaiversPanel({ tenantId, institutionId }: { tenantId: string; institutionId: string }) {
  const load = useCallback(() => lateFeeService.waivers(tenantId, institutionId), [tenantId, institutionId]);
  const { data, loading, denied, error, reload } = useLoad(load);
  const headers = ["Student", "Instalment", "Amount", "Reason", "Status"];

  if (denied) return <PermissionDeniedState details={denied} />;
  return (
    <Panel title="Waiver requests" description="Approvers decide these under Approvals. A rejected late fee can be asked for again.">
      {error ? <ErrorState title="The requests could not be loaded" message={error} action={<Button variant="secondary" onClick={reload}>Try again</Button>} />
        : !data || (loading && data.length === 0) ? <SkeletonTable columns={headers.length} rows={4} />
        : data.length === 0 ? <EmptyState icon="file-text" title="No waiver requests yet" description="Ask for one from the list of late fees." />
        : <DataTable headers={headers} ariaLabel="Late fee waiver requests">
            {data.map((row) => <tr key={row.id}>
              <td><strong>{row.studentName}</strong><p className="app-card__meta">{row.studentCode}</p></td>
              <td>#{row.installmentNumber}<p className="app-card__meta">Due {formatDay(row.dueDate)}</p></td>
              <td>{money(row.amount)}<p className="app-card__meta">Late fee up to {formatDay(row.finedUntil)}</p></td>
              <td>{row.reason}</td>
              <td>
                <StatusBadge value={row.status} label={LABEL[row.status]} />
                <p className="app-card__meta">{row.decisionRemark || `Asked ${formatDateTime(row.requestedAt)}`}</p>
              </td>
            </tr>)}
          </DataTable>}
    </Panel>
  );
}
