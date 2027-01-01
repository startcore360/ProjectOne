import { useEffect, useState } from "react";
import api from "../../../services/axios";
import { Button, DataTable, Modal, Notice, Panel } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { formatDay } from "../../../utils/dateUtils";
import { money } from "../lib/feeText";
import PrintableFeeReceipt, { type FeeReceiptDetails } from "./PrintableFeeReceipt";

type LedgerEntry = { entryType: string; paymentId?: string | null; amount: number; postingDate: string };
type Payment = { paymentId: string; date: string; amount: number };

/** One row per payment: a payment can be split over several ledger lines. */
function paymentsOf(entries: LedgerEntry[]): Payment[] {
  const byPayment = new Map<string, Payment>();
  for (const entry of entries) {
    if (entry.entryType !== "PAYMENT" || !entry.paymentId) continue;
    const found = byPayment.get(entry.paymentId) ?? { paymentId: entry.paymentId, date: entry.postingDate, amount: 0 };
    found.amount += Number(entry.amount);
    byPayment.set(entry.paymentId, found);
  }
  return [...byPayment.values()].reverse();
}

/** Past payments of one fee account, so a receipt can be opened and printed again at any time. */
export default function PaymentHistory({ tenantId, accountId, version = 0 }: {
  tenantId: string;
  accountId: string;
  /** Raise it to read the list again after a new payment. */
  version?: number;
}) {
  const [payments, setPayments] = useState<Payment[]>([]);
  const [error, setError] = useState("");
  const [receipt, setReceipt] = useState<FeeReceiptDetails | null>(null);
  const [opening, setOpening] = useState("");

  useEffect(() => {
    let active = true;
    setPayments([]);
    setError("");
    api.get<{ entries?: LedgerEntry[] }>(`/tenants/${tenantId}/student-fee-accounts/${accountId}/ledger`)
      .then((response) => { if (active) setPayments(paymentsOf(Array.isArray(response.data?.entries) ? response.data.entries : [])); })
      .catch((cause) => { if (active) setError(getApiErrorMessage(cause)); });
    return () => { active = false; };
  }, [tenantId, accountId, version]);

  async function open(paymentId: string) {
    setOpening(paymentId);
    setError("");
    try {
      const response = await api.get<FeeReceiptDetails>(`/tenants/${tenantId}/payments/${paymentId}/receipt`);
      setReceipt(response.data);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setOpening("");
    }
  }

  if (!payments.length && !error) return null;
  return (
    <Panel title="Payments made" description="Open any payment to see or print its receipt again.">
      {error && <Notice tone="danger" inline>{error}</Notice>}
      {payments.length > 0 && (
        <DataTable headers={["Paid on", "Amount", "Receipt"]} ariaLabel="Payments made" pagination={false}>
          {payments.map((payment) => (
            <tr key={payment.paymentId}>
              <td>{formatDay(payment.date)}</td>
              <td>{money(payment.amount)}</td>
              <td>
                <Button variant="secondary" size="sm" busy={opening === payment.paymentId}
                  onClick={() => void open(payment.paymentId)}>
                  View receipt
                </Button>
              </td>
            </tr>
          ))}
        </DataTable>
      )}
      {receipt && (
        <Modal isOpen onClose={() => setReceipt(null)} title="Fee receipt"
          description="Check the receipt, then print it or save it as a PDF." size="lg">
          <PrintableFeeReceipt receipt={receipt} />
        </Modal>
      )}
    </Panel>
  );
}
