import { useState } from "react";
import { DateField, FormModal, TextField } from "../../../../design-system/components";
import { getLocalDateString } from "../../../../utils/dateUtils";
import { getApiErrorMessage } from "../../../../services/apiHelper";

export interface SetGradingSchemeModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (schemeName: string, effectiveFrom: string) => Promise<void>;
  saving: boolean;
}

export function SetGradingSchemeModal({
  isOpen,
  onClose,
  onSubmit,
  saving,
}: SetGradingSchemeModalProps) {
  const [schemeName, setSchemeName] = useState("Standard 10-Point CGPA Scale");
  const [schemeEffectiveFrom, setSchemeEffectiveFrom] = useState(getLocalDateString());
  const [modalError, setModalError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<{ name?: string; from?: string }>({});

  const handleClose = () => {
    setModalError("");
    setFieldErrors({});
    onClose();
  };

  const handleSubmit = async () => {
    setModalError("");
    const next: typeof fieldErrors = {};
    if (!schemeName.trim()) next.name = "Enter a name for the grading scheme.";
    if (!schemeEffectiveFrom) next.from = "Choose when the scheme takes effect.";
    setFieldErrors(next);
    if (next.name || next.from) return;
    try {
      await onSubmit(schemeName.trim(), schemeEffectiveFrom);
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
      title="Set the grading scheme"
      description="Choose how marks turn into grades for this institution."
      onSubmit={handleSubmit}
      submitLabel="Save scheme"
      busy={saving}
      error={modalError}
      size="sm"
    >
      <TextField
        id="scheme-name"
        label="Scheme name"
        type="text"
        value={schemeName}
        onChange={(e) => setSchemeName(e.target.value)}
        error={fieldErrors.name}
        required
      />
      <DateField
        id="scheme-effective-from"
        label="Effective from"
        value={schemeEffectiveFrom}
        onChange={(e) => setSchemeEffectiveFrom(e.target.value)}
        error={fieldErrors.from}
        required
      />
    </FormModal>
  );
}

export default SetGradingSchemeModal;
