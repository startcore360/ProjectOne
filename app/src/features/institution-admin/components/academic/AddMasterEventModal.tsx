import { useState } from "react";
import {
  DateField,
  FormModal,
  Notice,
  SelectField,
  TextField,
} from "../../../../design-system/components";
import { formatDay } from "../../lib/formatDate";

export interface AcademicSessionOption {
  academicSessionId: string;
  sessionLabel: string;
  startDate: string;
  endDate: string;
}

export interface AddMasterEventModalProps {
  isOpen: boolean;
  onClose: () => void;
  sessions: AcademicSessionOption[];
  onSubmit: (data: {
    academicSessionId: string;
    eventType: string;
    title: string;
    startDate: string;
    endDate: string;
  }) => Promise<void>;
  submitting: boolean;
  error: string | null;
}

export function AddMasterEventModal({
  isOpen,
  onClose,
  sessions,
  onSubmit,
  submitting,
  error,
}: AddMasterEventModalProps) {
  const [targetSessionId, setTargetSessionId] = useState(sessions[0]?.academicSessionId ?? "");
  const [masterEventType, setMasterEventType] = useState("SEMESTER_DATES");
  const [masterEventTitle, setMasterEventTitle] = useState("");
  const [masterEventStart, setMasterEventStart] = useState("");
  const [masterEventEnd, setMasterEventEnd] = useState("");
  const noSessions = sessions.length === 0;

  const handleSubmit = async () => {
    await onSubmit({
      academicSessionId: targetSessionId || sessions[0]?.academicSessionId || "",
      eventType: masterEventType,
      title: masterEventTitle.trim(),
      startDate: masterEventStart,
      endDate: masterEventEnd,
    });
    setMasterEventTitle("");
  };

  return (
    <FormModal
      isOpen={isOpen}
      onClose={onClose}
      title="Add calendar event"
      description="Add semester dates, holidays or exam days to the calendar."
      onSubmit={handleSubmit}
      submitLabel="Add event"
      busy={submitting}
      submitDisabled={noSessions}
      error={error}
    >
      {noSessions ? (
        <Notice tone="warning" inline>
          No academic sessions are available yet. Create an academic session first, then return to
          add a calendar event.
        </Notice>
      ) : (
        <SelectField
          id="master-event-session-select"
          label="Academic session"
          value={targetSessionId || sessions[0]?.academicSessionId || ""}
          onChange={(e) => setTargetSessionId(e.target.value)}
        >
          {sessions.map((s) => (
            <option key={s.academicSessionId} value={s.academicSessionId}>
              {s.sessionLabel} ({formatDay(s.startDate)} to {formatDay(s.endDate)})
            </option>
          ))}
        </SelectField>
      )}
      <SelectField
        id="master-event-type-select"
        label="Event type"
        value={masterEventType}
        onChange={(e) => setMasterEventType(e.target.value)}
        options={[
          { value: "SEMESTER_DATES", label: "Semester dates" },
          { value: "UNIVERSITY_HOLIDAY", label: "University holiday" },
          { value: "EXAM_DAY", label: "Exam day" },
        ]}
      />
      <TextField
        id="master-event-title-input"
        label="Title"
        required
        value={masterEventTitle}
        onChange={(e) => setMasterEventTitle(e.target.value)}
        placeholder="e.g. Odd semester 2026 or Diwali break"
      />
      <div className="app-form-grid">
        <DateField
          id="master-event-start-date"
          label="Start date"
          value={masterEventStart}
          onChange={(e) => setMasterEventStart(e.target.value)}
          required
        />
        <DateField
          id="master-event-end-date"
          label="End date"
          value={masterEventEnd}
          onChange={(e) => setMasterEventEnd(e.target.value)}
          required
        />
      </div>
      {noSessions ? (
        <p className="eds-field__hint">The event can be added once an academic session exists.</p>
      ) : null}
    </FormModal>
  );
}

export default AddMasterEventModal;
