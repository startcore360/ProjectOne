import { useState } from "react";
import { DateField, FormModal, SelectField, TextField } from "../../../../design-system/components";
import { getLocalDateString } from "../../../../utils/dateUtils";

/** The session must end after it starts (the database refuses an end date on or before the start date). */
function dayAfter(isoDate: string): string | undefined {
  if (!isoDate) return undefined;
  const [y, m, d] = isoDate.split("-").map(Number);
  return getLocalDateString(new Date(y, m - 1, d + 1));
}

export interface AddAcademicSessionModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSubmit: (data: {
    sessionLabel: string;
    academicYear: number;
    startDate: string;
    endDate: string;
    status: string;
  }) => Promise<void>;
  submitting: boolean;
  error: string | null;
}

export function AddAcademicSessionModal({
  isOpen,
  onClose,
  onSubmit,
  submitting,
  error,
}: AddAcademicSessionModalProps) {
  const [sessionLabel, setSessionLabel] = useState("");
  const [academicYear, setAcademicYear] = useState(2026);
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [status, setStatus] = useState("PLANNED");

  const handleSubmit = async () => {
    await onSubmit({
      sessionLabel: sessionLabel.trim(),
      academicYear,
      startDate,
      endDate,
      status,
    });
    setSessionLabel("");
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={onClose}
      title="Create academic session"
      description="Give the academic session a name and set its start and end dates."
      onSubmit={handleSubmit}
      submitLabel="Create session"
      busy={submitting}
      error={error}
    >
      <TextField
        id="session-label-input"
        label="Session label"
        required
        minLength={4}
        maxLength={20}
        value={sessionLabel}
        onChange={(e) => setSessionLabel(e.target.value)}
        placeholder="e.g. 2026-27"
      />
      <div className="app-form-grid">
        <TextField
          id="session-academic-year"
          label="Academic year"
          type="number"
          value={academicYear}
          onChange={(e) => setAcademicYear(Number(e.target.value))}
          min={2000}
          max={2200}
          required
        />
        <SelectField
          id="session-status"
          label="Status"
          value={status}
          onChange={(e) => setStatus(e.target.value)}
          options={[
            { value: "PLANNED", label: "Planned" },
            { value: "ACTIVE", label: "Active" },
            { value: "CLOSED", label: "Closed" },
          ]}
        />
      </div>
      <div className="app-form-grid">
        <DateField
          id="session-start-date"
          label="Start date"
          value={startDate}
          onChange={(e) => setStartDate(e.target.value)}
          required
        />
        <DateField
          id="session-end-date"
          label="End date"
          min={dayAfter(startDate)}
          value={endDate}
          onChange={(e) => setEndDate(e.target.value)}
          required
        />
      </div>
    </FormModal>
  );
}

export default AddAcademicSessionModal;
