import { useState, type FormEvent } from "react";
import { Button, Modal, Notice, TextField } from "../../../../design-system/components";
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

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    await onSubmit(deptCode, deptName);
    setDeptCode("");
    setDeptName("");
    setCodeEdited(false);
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={() => {
        setDeptCode("");
        setDeptName("");
        onClose();
      }}
      title="Add Department"
      titleId="add-dept-title"
      description="Create an academic department for this college."
      size="sm"
    >
      <form onSubmit={handleSubmit} className="app-form">
        {error && <Notice tone="danger">{error}</Notice>}
        <TextField
          id="dept-name-input"
          label="Department name"
          required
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
          value={deptCode}
          onChange={(e) => { setDeptCode(e.target.value.toUpperCase()); setCodeEdited(true); }}
          placeholder="e.g. CSE"
          hint="A short name used in lists and reports. We suggest one from the name; change it if you like."
        />
        <footer>
          <Button
            type="button"
            variant="secondary"
            onClick={() => {
              setDeptCode("");
              setDeptName("");
              onClose();
            }}
            disabled={submitting}
          >
            Cancel
          </Button>
          <Button type="submit" variant="primary" busy={submitting}>
            Create Department
          </Button>
        </footer>
      </form>
    </Modal>
  );
}

export default AddDepartmentModal;
