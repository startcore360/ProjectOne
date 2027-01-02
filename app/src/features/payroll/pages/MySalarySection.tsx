import { useCallback, useEffect, useState } from "react";
import { Button, DataTable, EmptyState, ErrorState, Panel, SkeletonTable } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { formatDay } from "../../../utils/dateUtils";
import { payrollService, type OwnSalary } from "../api/payrollService";

const rupees = (value: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(Number(value || 0));

/** TPA-27: the signed-in staff member's own approved salary. A change that is waiting or was rejected is never sent. */
export default function MySalarySection({ tenantId }: { tenantId: string }) {
  const [rows, setRows] = useState<OwnSalary[] | null>(null);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setError("");
    try {
      setRows(await payrollService.mySalary(tenantId));
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    }
  }, [tenantId]);

  useEffect(() => {
    void Promise.resolve().then(load);
  }, [load]);

  return (
    <Panel title="My salary" description="Your approved monthly salary, before deductions.">
      {error ? (
        <ErrorState title="Your salary could not be loaded" message={error}
          action={<Button variant="secondary" onClick={() => void load()}>Try again</Button>} />
      ) : !rows ? (
        <SkeletonTable rows={1} columns={4} />
      ) : rows.length === 0 ? (
        <EmptyState title="No approved salary yet" description="Your salary appears here after it is set and approved." />
      ) : (
        <DataTable headers={["Institution", "Basic salary", "Total monthly earnings", "From"]} pagination={false}>
          {rows.map((row) => (
            <tr key={row.institutionId}>
              <td>{row.institutionName}</td>
              <td>{rupees(row.basicAmount)}</td>
              <td>{rupees(row.monthlyEarnings)}</td>
              <td>{formatDay(row.effectiveFrom)}</td>
            </tr>
          ))}
        </DataTable>
      )}
    </Panel>
  );
}
