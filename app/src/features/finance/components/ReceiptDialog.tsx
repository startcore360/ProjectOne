import { useState } from "react";
import api from "../../../services/axios";
import { Button, Modal, Notice, SkeletonText } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useFeeData } from "../lib/useFeeData";
import LoadProblem from "./LoadProblem";
import PrintableFeeReceipt, { type FeeReceiptDetails } from "./PrintableFeeReceipt";

type Props = {
  tenantId: string;
  /** The payment whose receipt is opened. */
  paymentId: string;
  onClose: () => void;
  title?: string;
  description?: string;
};

/** Open, print or save one receipt. Used wherever a receipt can be opened. */
export default function ReceiptDialog({
  tenantId, paymentId, onClose, title = "Fee receipt", description = "Print the receipt or save it as a PDF file.",
}: Props) {
  const address = `/tenants/${tenantId}/payments/${paymentId}/receipt`;
  const { data: receipt, loading, error, reload } = useFeeData<FeeReceiptDetails>(address);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState("");

  async function savePdf() {
    if (!receipt) return;
    setSaving(true);
    setSaveError("");
    try {
      const response = await api.get<Blob>(`${address}/pdf`, { responseType: "blob" });
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = `receipt-${receipt.receiptLabel.replace(/[^A-Za-z0-9]+/g, "-")}.pdf`;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (cause) {
      setSaveError(`The PDF was not saved. ${getApiErrorMessage(cause)}`);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal isOpen onClose={onClose} title={title} description={description} size="lg"
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>Close</Button>
          <Button variant="secondary" disabled={!receipt} busy={saving} onClick={() => void savePdf()}>Save as PDF</Button>
          <Button disabled={!receipt} onClick={() => window.print()}>Print receipt</Button>
        </>
      }>
      {loading && <div role="status" aria-label="Loading the receipt"><SkeletonText lines={5} height="1.5rem" /></div>}
      {error ? <LoadProblem title="The receipt did not open" error={error} onRetry={reload} /> : null}
      {saveError && <Notice tone="danger" inline>{saveError}</Notice>}
      {receipt && <PrintableFeeReceipt receipt={receipt} />}
    </Modal>
  );
}
