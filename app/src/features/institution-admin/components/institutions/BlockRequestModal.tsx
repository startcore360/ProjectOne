import { useState } from "react";
import { FormModal, TextAreaField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type InstitutionItem } from "../../api/institutionService";

export interface BlockRequestModalProps {
  tenantId: string;
  institution: InstitutionItem | null;
  onClose: () => void;
  onSubmitted: (message: string) => void;
}

export function BlockRequestModal({
  tenantId,
  institution,
  onClose,
  onSubmitted,
}: BlockRequestModalProps) {
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  if (!institution) return null;

  const close = () => {
    setReason("");
    setReasonError(null);
    setError(null);
    onClose();
  };

  const handleSubmit = async () => {
    if (!reason.trim()) {
      setReasonError("Enter a reason for the block request.");
      return;
    }
    setReasonError(null);
    setError(null);
    try {
      const res = await institutionService.requestBlock(
        tenantId,
        institution.institutionId,
        reason.trim(),
      );
      onSubmitted(res.message);
      setReason("");
      onClose();
    } catch (err: unknown) {
      setError(getApiErrorMessage(err));
    }
  };

  return (
    <FormModal
      isOpen={!!institution}
      onClose={close}
      title={`Request to block ${institution.institutionName}`}
      description="Submit a formal institution block request for Vice Chancellor review."
      size="sm"
      onSubmit={handleSubmit}
      submitLabel="Submit block request"
      submitTone="danger"
      error={error}
    >
      <TextAreaField
        id="block-reason"
        label="Reason for blocking"
        required
        rows={4}
        value={reason}
        error={reasonError ?? undefined}
        onChange={(e) => setReason(e.target.value)}
        placeholder="e.g. Repeated regulatory non-compliance during state board inspection."
      />
    </FormModal>
  );
}

export default BlockRequestModal;
