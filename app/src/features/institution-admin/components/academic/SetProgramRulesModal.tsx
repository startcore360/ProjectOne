import { useState } from "react";
import { DateField, FormModal } from "../../../../design-system/components";
import {
  JsonDocumentBuilder,
  type DocumentValue,
} from "../../../../design-system/components/JsonDocumentBuilder";
import { getLocalDateString } from "../../../../utils/dateUtils";
import { getApiErrorMessage } from "../../../../services/apiHelper";

export interface SetProgramRulesModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (ruleJson: string, effectiveFrom: string) => Promise<void>;
  saving: boolean;
}

export function SetProgramRulesModal({
  isOpen,
  onClose,
  onSubmit,
  saving,
}: SetProgramRulesModalProps) {
  const [ruleDocument, setRuleDocument] = useState<Record<string, DocumentValue>>({
    minCredits: 160,
  });
  const [ruleEffectiveFrom, setRuleEffectiveFrom] = useState(getLocalDateString());
  const [modalError, setModalError] = useState("");
  const [dateError, setDateError] = useState("");

  const handleClose = () => {
    setModalError("");
    setDateError("");
    onClose();
  };

  const handleSubmit = async () => {
    setModalError("");
    setDateError("");
    if (Object.keys(ruleDocument).length === 0) {
      setModalError("Add at least one programme requirement before saving.");
      return;
    }
    if (!ruleEffectiveFrom) {
      setDateError("Choose when these requirements take effect.");
      return;
    }
    try {
      await onSubmit(JSON.stringify(ruleDocument), ruleEffectiveFrom);
      handleClose();
    } catch (err: unknown) {
      setModalError(getApiErrorMessage(err));
    }
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={handleClose}
      kicker="ACADEMIC GOVERNANCE"
      title="Set curriculum rules"
      description="The requirements a programme's students must meet, such as credits or required subjects."
      onSubmit={handleSubmit}
      submitLabel="Save rules"
      busy={saving}
      error={modalError}
      size="lg"
    >
      <JsonDocumentBuilder
        title="Programme requirements"
        description="Add the requirements that apply to this programme. You can use numbers, text, yes/no values, groups and lists."
        value={ruleDocument}
        onChange={setRuleDocument}
      />
      <DateField
        id="rule-effective-from"
        label="Effective from"
        value={ruleEffectiveFrom}
        onChange={(e) => setRuleEffectiveFrom(e.target.value)}
        error={dateError}
        required
      />
    </FormModal>
  );
}

export default SetProgramRulesModal;
