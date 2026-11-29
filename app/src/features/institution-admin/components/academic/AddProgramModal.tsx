import { useState, type FormEvent } from "react";
import { Button, Modal, Notice, SelectField, TextField } from "../../../../design-system/components";
import { suggestShortCode } from "../../lib/idFormat";

export interface DepartmentOption {
  departmentId: string;
  departmentCode: string;
  departmentName: string;
}

export interface AddProgramModalProps {
  isOpen: boolean;
  onClose: () => void;
  departments: DepartmentOption[];
  onSubmit: (data: {
    departmentId: string;
    programCode: string;
    programName: string;
    durationYears: number;
    semestersPerYear: number;
  }) => Promise<void>;
  submitting: boolean;
  error: string | null;
}

export function AddProgramModal({
  isOpen,
  onClose,
  departments,
  onSubmit,
  submitting,
  error,
}: AddProgramModalProps) {
  const [deptId, setDeptId] = useState(departments[0]?.departmentId ?? "");
  const [progCode, setProgCode] = useState("");
  const [progName, setProgName] = useState("");
  const [codeEdited, setCodeEdited] = useState(false);
  const [durationYears, setDurationYears] = useState(4);
  const [semestersPerYear, setSemestersPerYear] = useState(2);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    await onSubmit({
      departmentId: deptId || departments[0]?.departmentId || "",
      programCode: progCode.trim(),
      programName: progName.trim(),
      durationYears,
      semestersPerYear,
    });
    setProgCode("");
    setProgName("");
    setCodeEdited(false);
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Add Degree Program"
      titleId="add-prog-title"
      description="Create a degree program under a department [STRUCTURE_MANAGE]."
      size="md"
    >
      <form onSubmit={handleSubmit} style={{ padding: "0.5rem 0" }}>
        {error && (
          <div style={{ marginBottom: "1rem" }}>
            <Notice tone="danger">{error}</Notice>
          </div>
        )}
        <SelectField
          id="prog-dept-select"
          label="Owning Department"
          value={deptId || departments[0]?.departmentId || ""}
          onChange={(e) => setDeptId(e.target.value)}
        >
          {departments.map((d) => (
            <option key={d.departmentId} value={d.departmentId}>
              {d.departmentCode} — {d.departmentName}
            </option>
          ))}
        </SelectField>
        <TextField
          id="prog-name-input"
          label="Programme name"
          required
          value={progName}
          onChange={(e) => {
            setProgName(e.target.value);
            if (!codeEdited) setProgCode(suggestShortCode(e.target.value));
          }}
          placeholder="e.g. Bachelor of Technology in Computer Science"
        />
        <TextField
          id="prog-code-input"
          label="Short code"
          required
          value={progCode}
          onChange={(e) => { setProgCode(e.target.value.toUpperCase()); setCodeEdited(true); }}
          placeholder="e.g. BTCS"
          hint="A short name used in lists and reports. We suggest one from the name; change it if you like."
        />
        <div className="app-form-grid">
          <TextField
            id="prog-duration-input"
            label="Years"
            type="number"
            required
            value={String(durationYears)}
            onChange={(e) => setDurationYears(Number(e.target.value))}
          />
          <TextField
            id="prog-sems-input"
            label="Semesters per year"
            type="number"
            required
            value={String(semestersPerYear)}
            onChange={(e) => setSemestersPerYear(Number(e.target.value))}
          />
        </div>
        <footer>
          <Button type="button" variant="secondary" onClick={onClose} disabled={submitting}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" busy={submitting}>
            Create Program
          </Button>
        </footer>
      </form>
    </Modal>
  );
}

export default AddProgramModal;
