import { useState } from "react";
import { FormModal, TextAreaField, TextField } from "../../../../design-system/components";

export interface UnlockTermModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (reason: string, hours: number) => Promise<void>;
  unlocking: boolean;
}

const MIN_REASON = 20;

export function UnlockTermModal({ isOpen, onClose, onSubmit, unlocking }: UnlockTermModalProps) {
  const [reason, setReason] = useState("");
  const length = reason.trim().length;
  const tooShort = length < MIN_REASON;

  const handleSubmit = async () => {
    if (tooShort) return;
    await onSubmit(reason.trim(), 72);
    setReason("");
  };

  const close = () => {
    setReason("");
    onClose();
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={close}
      kicker="TEMPORARY ACCESS"
      title="Temporary term unlock"
      description="Enter at least 20 characters explaining the emergency. Access is restored for exactly 72 hours, then the term locks automatically."
      onSubmit={handleSubmit}
      submitLabel="Confirm unlock"
      busy={unlocking}
      submitDisabled={tooShort}
      size="sm"
    >
      <TextAreaField
        id="unlock-reason"
        label="Reason for unlocking (at least 20 characters)"
        rows={3}
        required
        minLength={MIN_REASON}
        maxLength={500}
        placeholder="Explain the emergency and the reason for temporary access"
        value={reason}
        onChange={(e) => setReason(e.target.value)}
        hint={
          tooShort
            ? `${length} of ${MIN_REASON} characters. Unlock stays off until the reason is long enough.`
            : `${length} characters.`
        }
      />
      <TextField
        id="unlock-duration"
        type="number"
        label="Unlock duration in hours (fixed)"
        value={72}
        disabled
        readOnly
      />
    </FormModal>
  );
}

export default UnlockTermModal;
