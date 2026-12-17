import { useState } from "react";
import { FormModal, SelectField, TextField } from "../../../../design-system/components";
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

  const handleSubmit = async () => {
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
    <FormModal
      isOpen={isOpen}
      onClose={onClose}
      title="Add degree program"
      description="Add a degree program under a department."
      onSubmit={handleSubmit}
      submitLabel="Create program"
      busy={submitting}
      error={error}
    >
      <SelectField
        id="prog-dept-select"
        label="Owning department"
        required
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
        minLength={2}
        maxLength={200}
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
        maxLength={20}
        pattern="[A-Z0-9_.\-]{2,20}"
        patternMessage="Use 2 to 20 capital letters, digits, dots, dashes or underscores."
        value={progCode}
        onChange={(e) => {
          setProgCode(e.target.value.toUpperCase());
          setCodeEdited(true);
        }}
        placeholder="e.g. BTCS"
        hint="A short name used in lists and reports. We suggest one from the name; change it if you like."
      />
      <div className="app-form-grid">
        <TextField
          id="prog-duration-input"
          label="Years"
          type="number"
          min={1}
          max={10}
          required
          value={String(durationYears)}
          onChange={(e) => setDurationYears(Number(e.target.value))}
        />
        <TextField
          id="prog-sems-input"
          label="Semesters per year"
          type="number"
          min={1}
          max={6}
          required
          value={String(semestersPerYear)}
          onChange={(e) => setSemestersPerYear(Number(e.target.value))}
        />
      </div>
    </FormModal>
  );
}

export default AddProgramModal;
