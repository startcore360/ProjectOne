import { useCallback, useState } from "react";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  PermissionDeniedState,
  SelectField,
  SkeletonTable,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { leaveService, type UnpaidLeave } from "../api/leaveService";
import { useLoad } from "../hooks/useLoad";
import { leaveDates } from "../utils/leaveText";

const plural = (days: number) => (days === 1 ? "1 day" : `${days} days`);

/** UD-52: HR confirms the unpaid days of leave that is already approved. The payroll of that month waits for it. */
export default function UnpaidLeavePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const { confirm, dialog } = useConfirm();
  const toast = useFeedback();
  const [institutionId, setInstitutionId] = useState("");
  const [confirming, setConfirming] = useState("");
  const [actionError, setActionError] = useState("");
  const load = useCallback(() => leaveService.unpaidToConfirm(tenantId ?? "", institutionId), [tenantId, institutionId]);
  const { data, loading, error, denied, reload } = useLoad(load, Boolean(tenantId));

  async function confirmRow(row: UnpaidLeave) {
    if (!tenantId) return;
    const ok = await confirm({
      title: "Confirm these unpaid days?",
      message: `${row.staffName} will not be paid for ${plural(row.unpaidDays)} (${leaveDates(row.startDate, row.endDate)}). You cannot undo this here.`,
      confirmLabel: "Confirm",
    });
    if (!ok) return;
    setActionError("");
    setConfirming(row.leaveRequestId);
    try {
      await leaveService.confirmUnpaid(tenantId, row.leaveRequestId);
      toast.success(`The unpaid days of ${row.staffName} are confirmed.`);
    } catch (cause) {
      setActionError(getApiErrorMessage(cause));
    } finally {
      setConfirming("");
      reload(); // also after an error: someone else may have confirmed it
    }
  }

  const severalInstitutions = institutions.length > 1;
  const headers = ["Staff member", ...(severalInstitutions ? ["Institution"] : []), "Leave", "Dates", "Days taken", "Unpaid days", "Actions"];

  return (
    <div className="app-page">
      <PageHeader
        title="Unpaid leave to confirm"
        description="Approved leave with days that will not be paid. Payroll for the month waits until these days are confirmed."
      />
      {actionError && <Notice tone="danger" inline>{actionError}</Notice>}
      {denied ? (
        <PermissionDeniedState details={denied} />
      ) : error ? (
        <ErrorState title="The list could not be loaded" message={error} action={<Button variant="secondary" onClick={reload}>Try again</Button>} />
      ) : (
        <Panel title="Waiting for confirmation" description="Check the days, then choose Confirm. The leave itself is already approved.">
          {severalInstitutions && (
            <div className="app-filter-bar">
              <SelectField
                id="unpaid-leave-institution"
                label="Institution"
                value={institutionId}
                onChange={(event) => setInstitutionId(event.target.value)}
                options={[
                  { value: "", label: "All institutions" },
                  ...institutions.map((item) => ({ value: item.institutionId, label: item.institutionName })),
                ]}
              />
            </div>
          )}
          {!data || (loading && data.length === 0) ? (
            <SkeletonTable columns={headers.length} rows={4} />
          ) : data.length === 0 ? (
            <EmptyState icon="check-circle" title="Nothing to confirm" description="No approved leave has unpaid days waiting." />
          ) : (
            <DataTable headers={headers} ariaLabel="Unpaid leave to confirm">
              {data.map((row) => (
                <tr key={row.leaveRequestId}>
                  <td>
                    <strong>{row.staffName}</strong>
                    {row.staffCode && <p className="app-card__meta">{row.staffCode}</p>}
                  </td>
                  {severalInstitutions && <td>{row.institutionName}</td>}
                  <td>{row.leaveTypeName}</td>
                  <td>{leaveDates(row.startDate, row.endDate)}</td>
                  <td>{plural(row.days)}</td>
                  <td>{plural(row.unpaidDays)}</td>
                  <td>
                    {row.canConfirm ? (
                      <Button
                        size="sm"
                        busy={confirming === row.leaveRequestId}
                        disabled={Boolean(confirming)}
                        aria-label={`Confirm unpaid days of ${row.staffName}`}
                        onClick={() => void confirmRow(row)}
                      >
                        Confirm
                      </Button>
                    ) : (
                      <p className="app-card__meta">Another HR Manager or Admin confirms this</p>
                    )}
                  </td>
                </tr>
              ))}
            </DataTable>
          )}
        </Panel>
      )}
      {dialog}
    </div>
  );
}
