import { useEffect, useState } from "react";
import { Button, Notice, Panel } from "../../../design-system/components";
import type { ReceiptRow } from "../lib/feeAccount";
import { useFeeData } from "../lib/useFeeData";
import LoadProblem from "./LoadProblem";
import ReceiptDialog from "./ReceiptDialog";
import ReceiptTable from "./ReceiptTable";

/** Students and parents: the receipts of their own fee accounts. Nothing has to be typed. */
export default function MyReceipts({ tenantId, refreshKey = 0 }: { tenantId: string; /** Change it to load the list again. */ refreshKey?: number }) {
  const { data, loading, busy, error, reload } = useFeeData<ReceiptRow[]>(tenantId ? `/tenants/${tenantId}/me/fee-receipts` : null);
  const [paymentId, setPaymentId] = useState("");
  useEffect(() => { if (refreshKey > 0) reload(); }, [refreshKey, reload]);

  return (
    <Panel title="Receipts" description="Every payment that was confirmed has a receipt here. A new online payment can take a few minutes."
      action={<Button variant="secondary" size="sm" busy={busy} onClick={reload}>Refresh receipts</Button>}>
      {error
        ? <div className="app-panel__body"><LoadProblem title="The receipts did not load" error={error} onRetry={reload} /></div>
        : <ReceiptTable rows={data} loading={loading} emptyMessage="No receipts yet. A receipt shows here after a payment is confirmed." onOpen={setPaymentId} />}
      {(data?.length ?? 0) >= 200 && <div className="app-panel__body"><Notice tone="info">Showing the newest 200 receipts.</Notice></div>}
      {paymentId && <ReceiptDialog tenantId={tenantId} paymentId={paymentId} onClose={() => setPaymentId("")} />}
    </Panel>
  );
}
