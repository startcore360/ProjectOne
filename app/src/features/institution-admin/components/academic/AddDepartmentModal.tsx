import { useState } from "react";
import { FormModal, TextField } from "../../../../design-system/components";
import { suggestShortCode } from "../../lib/idFormat";

export interface AddDepartmentModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (deptCode: string, deptName: string) => Promise<void>;
  submitting: boolean;
  error: string | null;
}

export function AddDepartmentModal({
  isOpen,
  onClose,
  onSubmit,
  submitting,
  error,
}: AddDepartmentModalProps) {
  const [deptCode, setDeptCode] = useState("");
  const [deptName, setDeptName] = useState("");
  const [codeEdited, setCodeEdited] = useState(false);

  const reset = () => {
    setDeptCode("");
    setDeptName("");
    setCodeEdited(false);
  };

  const handleSubmit = async () => {
    await onSubmit(deptCode, deptName);
    reset();
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={() => {
        reset();
        onClose();
      }}
      title="Add department"
      description="Create an academic department for this college."
      onSubmit={handleSubmit}
      submitLabel="Create department"
      busy={submitting}
      error={error}
      size="sm"
    >
      <TextField
        id="dept-name-input"
        label="Department name"
        required
        minLength={2}
        maxLength={150}
        value={deptName}
        onChange={(e) => {
          setDeptName(e.target.value);
          if (!codeEdited) setDeptCode(suggestShortCode(e.target.value));
        }}
        placeholder="e.g. Computer Science and Engineering"
      />
      <TextField
        id="dept-code-input"
        label="Short code"
        required
        maxLength={20}
        pattern="[A-Z0-9_\-]{2,20}"
        patternMessage="Use 2 to 20 capital letters, digits, dashes or underscores."
        value={deptCode}
        onChange={(e) => {
          setDeptCode(e.target.value.toUpperCase());
          setCodeEdited(true);
        }}
        placeholder="e.g. CSE"
        hint="A short name used in lists and reports. We suggest one from the name; change it if you like."
      />
    </FormModal>
  );
}

export default AddDepartmentModal;
