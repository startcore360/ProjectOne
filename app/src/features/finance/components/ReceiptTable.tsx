import { Badge, Button, DataTable } from "../../../design-system/components";
import { formatDateTime } from "../../../utils/dateUtils";
import { paymentMethodText, type ReceiptRow } from "../lib/feeAccount";
import { money } from "../lib/feeText";

type Props = {
  rows: ReceiptRow[] | undefined;
  loading: boolean;
  emptyMessage: string;
  onOpen: (paymentId: string) => void;
};

/** Receipts with a button to open each one. A cancelled receipt is listed but cannot be opened or printed. */
export default function ReceiptTable({ rows, loading, emptyMessage, onOpen }: Props) {
  return (
    <DataTable headers={["Receipt", "Student", "Paid on", "How", "Amount", "Status", "Action"]} ariaLabel="Receipts"
      loading={loading} loadingLabel="Loading receipts" empty={!rows?.length} emptyMessage={emptyMessage}>
      {rows?.map((row) => {
        const valid = row.status === "ISSUED";
        return (
          // One payment can have a cancelled receipt and a new one, so the number is part of the key.
          <tr key={`${row.paymentId}-${row.financialYear}-${row.receiptLabel}`}>
            <td><strong>{row.receiptLabel}</strong></td>
            <td>{row.studentName} · {row.studentCode}</td>
            <td>{formatDateTime(row.paidAt)}</td>
            <td>{paymentMethodText(row.paymentMethod)}</td>
            <td>{money(row.amount)}</td>
            <td><Badge tone={valid ? "success" : "neutral"}>{valid ? "Valid" : "Cancelled"}</Badge></td>
            <td>{valid ? <Button size="sm" variant="secondary" aria-label={`Open receipt ${row.receiptLabel}`} onClick={() => onOpen(row.paymentId)}>Open</Button> : null}</td>
          </tr>
        );
      })}
    </DataTable>
  );
}
