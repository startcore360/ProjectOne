import { useState } from "react";
import { FormModal, RadioGroup, TextAreaField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type InstitutionItem } from "../../api/institutionService";

export interface GovernanceDecisionModalProps {
  tenantId: string;
  institution: InstitutionItem | null;
  onClose: () => void;
  onDecided: (message: string) => void;
}

const DECISION_OPTIONS = [
  {
    value: "approve",
    label: "Approve block",
    hint: "Institution access is blocked immediately.",
  },
  { value: "reject", label: "Reject block / keep active" },
];

export function GovernanceDecisionModal({
  tenantId,
  institution,
  onClose,
  onDecided,
}: GovernanceDecisionModalProps) {
  const [approved, setApproved] = useState(true);
  const [notes, setNotes] = useState("");
  const [error, setError] = useState<string | null>(null);

  if (!institution) return null;

  const close = () => {
    setNotes("");
    setError(null);
    onClose();
  };

  const handleSubmit = async () => {
    setError(null);
    try {
      const res = await institutionService.decideBlock(
        tenantId,
        institution.institutionId,
        approved,
        notes.trim() || undefined,
      );
      onDecided(res.message);
      setNotes("");
      onClose();
    } catch (err: unknown) {
      setError(getApiErrorMessage(err));
    }
  };

  return (
    <FormModal
      isOpen={!!institution}
      onClose={close}
      title={`Review block decision: ${institution.institutionName}`}
      description="Record your decision on whether this institution should be blocked."
      size="sm"
      onSubmit={handleSubmit}
      submitLabel={approved ? "Approve block" : "Reject block"}
      submitTone={approved ? "danger" : "primary"}
      error={error}
    >
      <RadioGroup
        name="decision-choice"
        label="Executive decision"
        options={DECISION_OPTIONS}
        value={approved ? "approve" : "reject"}
        onChange={(value) => setApproved(value === "approve")}
      />
      <TextAreaField
        id="decision-notes"
        label="Decision notes"
        rows={3}
        value={notes}
        onChange={(e) => setNotes(e.target.value)}
        placeholder="Official executive findings and notes..."
      />
    </FormModal>
  );
}

export default GovernanceDecisionModal;
