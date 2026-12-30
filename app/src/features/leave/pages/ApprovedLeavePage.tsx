import { useCallback, useState } from "react";
import { useFeedback } from "../../../hooks";
import {
  Badge,
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Notice,
  PageHeader,
  PermissionDeniedState,
  SkeletonTable,
  useReasonDialog,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { leaveService, type ApprovedLeave } from "../api/leaveService";
import { useLoad } from "../hooks/useLoad";
import { askCancelReason, leaveDates, leaveLength, payrollWarning } from "../utils/leaveText";

/** Leave this person gave the last approval for. After the leave has started only they can cancel it. */
export default function ApprovedLeavePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const toast = useFeedback();
  const { ask, dialog } = useReasonDialog();
  const [cancelling, setCancelling] = useState("");
  const [actionError, setActionError] = useState("");
  const [warning, setWarning] = useState("");
  const load = useCallback(() => leaveService.approvedByMe(tenantId ?? ""), [tenantId]);
  const { data, error, denied, reload } = useLoad(load, Boolean(tenantId));

  async function cancel(row: ApprovedLeave) {
    if (!tenantId) return;
    const reason = await askCancelReason(
      ask,
      row.kind === "STAFF"
        ? `${row.personName}'s leave for ${leaveDates(row.startDate, row.endDate)} will be cancelled. All its days go back to the leave balance, also days already taken.`
        : `${row.personName}'s leave for ${leaveDates(row.startDate, row.endDate)} will be cancelled. The attendance register no longer shows approved leave for these days.`,
    );
    if (!reason) return;
    setActionError("");
    setWarning("");
    setCancelling(row.leaveRequestId);
    try {
      const result = await leaveService.cancelApproved(tenantId, row.leaveRequestId, reason);
      toast.success(`The leave of ${row.personName} was cancelled.`);
      setWarning(payrollWarning(result?.payrollMonthsToCheck));
    } catch (cause) {
      setActionError(getApiErrorMessage(cause));
    } finally {
      setCancelling("");
      reload();
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Approved leave"
        description="Leave you gave the last approval for, from the last 60 days onwards. Cancel it here if the person did not take it."
      />
      {actionError && <Notice tone="danger" inline>{actionError}</Notice>}
      {warning && <Notice tone="warning" inline>{warning}</Notice>}
      {denied ? (
        <PermissionDeniedState details={denied} />
      ) : error ? (
        <ErrorState title="Approved leave could not be loaded" message={error} action={<Button variant="secondary" onClick={reload}>Try again</Button>} />
      ) : !data ? (
        <SkeletonTable columns={6} rows={4} />
      ) : data.length === 0 ? (
        <EmptyState icon="calendar" title="No approved leave" description="Leave appears here after you give it the last approval." />
      ) : (
        <DataTable headers={["Name", "Who", "Leave", "Dates", "Length", "Actions"]} ariaLabel="Leave you approved">
          {data.map((row) => (
            <tr key={row.leaveRequestId}>
              <td><strong>{row.personName}</strong></td>
              <td><Badge tone="neutral">{row.kind === "STUDENT" ? "Student" : "Staff"}</Badge></td>
              <td>{row.leaveTypeName}</td>
              <td>{leaveDates(row.startDate, row.endDate)}</td>
              <td>{leaveLength(row.unit, row.days)}</td>
              <td>
                <Button
                  size="sm"
                  variant="secondary"
                  busy={cancelling === row.leaveRequestId}
                  disabled={Boolean(cancelling)}
                  aria-label={`Cancel leave of ${row.personName}`}
                  onClick={() => void cancel(row)}
                >
                  Cancel leave
                </Button>
              </td>
            </tr>
          ))}
        </DataTable>
      )}
      {dialog}
    </div>
  );
}
