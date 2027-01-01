import { useState } from "react";
import { FormModal, TextAreaField } from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { lateFeeService } from "../api/lateFeeService";
import { money } from "../lib/feeText";

export interface AskLateFeeWaiverDialogProps {
  open: boolean;
  onClose: () => void;
  tenantId: string;
  studentInstallmentId: string;
  studentName: string;
  /** The late fee on the instalment now: charged minus already waived. */
  fineAmount: number;
  onSaved: () => void;
}

/** Asks to waive the whole late fee of one instalment. One approval covers every day charged so far. */
export function AskLateFeeWaiverDialog({ open, onClose, tenantId, studentInstallmentId, studentName, fineAmount, onSaved }: AskLateFeeWaiverDialogProps) {
  const toast = useFeedback();
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");

  function close() {
    setReason("");
    setError("");
    onClose();
  }

  async function send() {
    setError("");
    try {
      const { approvalChain } = await lateFeeService.askWaiver(tenantId, studentInstallmentId, reason.trim());
      toast.success(`Sent for approval to ${approvalChain}.`);
      close();
      onSaved();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    }
  }

  return (
    <FormModal
      isOpen={open}
      onClose={close}
      title="Ask to waive the late fee"
      description={`${studentName} has a late fee of ${money(fineAmount)}. It stays until the request is approved.`}
      onSubmit={send}
      submitLabel="Send for approval"
      submitDisabled={!reason.trim()}
      error={error}
      size="sm"
    >
      <TextAreaField id="late-fee-waiver-reason" label="Reason" required maxLength={500} rows={3} value={reason}
        hint="The approver reads this." onChange={(event) => setReason(event.target.value)} />
      <p className="eds-field__hint">
        The request covers the late fee charged up to now. If the fee stays unpaid, new days can still add a late fee, up to the maximum.
      </p>
    </FormModal>
  );
}
