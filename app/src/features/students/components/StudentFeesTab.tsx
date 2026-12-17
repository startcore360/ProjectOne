import { useCallback, useEffect, useState } from "react";
import api from "../../../services/axios";
import {
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Kpi,
  Panel,
  SkeletonTable,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { getLocalDateString } from "../../../utils/dateUtils";

type Invoice = {
  invoiceId: string;
  studentCode: string;
  installmentNumber: number;
  dueDate: string;
  netDue: number;
  paidAmount: number;
  outstandingAmount: number;
  status: string;
};

// CI-014: show paise (two decimals), matching the invoice list. Rounding the summary tiles to whole
// rupees made three instalments of 12,666.67 read as 12,667 each (visually 38,001) while the exact
// total read 38,000 — the figures could never reconcile. Two decimals makes every figure add up.
const rupees = (value: unknown) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(Number(value ?? 0));
const readable = (code: string) =>
  code
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/^./, (c) => c.toUpperCase());
const showDate = (value: string) =>
  new Date(`${value.slice(0, 10)}T00:00:00`).toLocaleDateString("en-GB", {
    day: "numeric",
    month: "short",
    year: "numeric",
  });
const total = (rows: Invoice[], pick: (row: Invoice) => number) =>
  rows.reduce((sum, row) => sum + Number(pick(row) ?? 0), 0);

export function StudentFeesTab({
  tenantId,
  institutionId,
  studentCode,
}: {
  tenantId: string;
  institutionId: string;
  studentCode: string;
}) {
  const [rows, setRows] = useState<Invoice[] | null>(null);
  const [error, setError] = useState("");
  const fetchRows = useCallback(() => {
    api
      .get<Invoice[]>(`/tenants/${tenantId}/fee-invoices`, {
        params: { institutionId, q: studentCode },
      })
      // The search also matches names, so keep only this student's own invoices.
      .then((response) => {
        setRows(
          (Array.isArray(response.data) ? response.data : []).filter(
            (row) => row.studentCode === studentCode,
          ),
        );
        setError("");
      })
      .catch((cause) => setError(getApiErrorMessage(cause)));
  }, [tenantId, institutionId, studentCode]);
  // A retry clears the error first, so the loading state shows while it runs.
  const load = useCallback(() => {
    setError("");
    fetchRows();
  }, [fetchRows]);
  useEffect(() => {
    fetchRows();
  }, [fetchRows]);

  if (error)
    return (
      <ErrorState
        title="Fees could not be loaded"
        message={error}
        action={
          <Button variant="secondary" onClick={load}>
            Try again
          </Button>
        }
      />
    );
  if (!rows) return <SkeletonTable rows={4} />;
  if (!rows.length)
    return (
      <Panel title="Fees">
        <EmptyState
          title="No fee invoices yet"
          description="Invoices appear after an approved fee structure is assigned to this student."
        />
      </Panel>
    );

  const today = getLocalDateString();
  const overdue = rows.filter(
    (row) => row.dueDate.slice(0, 10) < today && Number(row.outstandingAmount) > 0,
  );
  const billed = total(rows, (row) => row.netDue);
  const paid = total(rows, (row) => row.paidAmount);
  return (
    <>
      <div className="kpi-grid">
        <Kpi
          label="Total fees"
          value={rupees(billed)}
          context={`${rows.length} instalments`}
          icon="chart"
          showSparkline={false}
        />
        <Kpi
          label="Paid"
          value={rupees(paid)}
          context="Received so far"
          icon="check-circle"
          showSparkline={false}
          progress={billed > 0 ? [paid, billed, "Share of fees paid"] : undefined}
        />
        <Kpi
          label="Still to pay"
          value={rupees(total(rows, (row) => row.outstandingAmount))}
          context="All instalments"
          icon="clock"
          showSparkline={false}
        />
        <Kpi
          label="Overdue"
          value={rupees(total(overdue, (row) => row.outstandingAmount))}
          context={`${overdue.length} past the due date`}
          icon="alert"
          showSparkline={false}
        />
      </div>
      <Panel title="Instalments" description="Each part of the fee and what is left on it.">
        <DataTable headers={["Instalment", "Due date", "Amount", "Paid", "To pay", "Status"]}>
          {rows.map((row) => (
            <tr key={row.invoiceId}>
              <td>{row.installmentNumber}</td>
              <td>{showDate(row.dueDate)}</td>
              <td>{rupees(row.netDue)}</td>
              <td>{rupees(row.paidAmount)}</td>
              <td>{rupees(row.outstandingAmount)}</td>
              <td>{readable(row.status)}</td>
            </tr>
          ))}
        </DataTable>
      </Panel>
    </>
  );
}
