import { useState } from "react";
import { FormModal, SelectField, TextField } from "../../../design-system/components";
import { useFormErrors } from "../../../hooks";
import api from "../../../services/axios";
import { checkPaper } from "../examPaperRules";
import { patternMarks, type ExamPattern } from "../api/examSetupApi";
import { ExamPatternSelect } from "./ExamPatternSelect";
import type { ExamCycleRow, ExamPaperRow, ExamRoom } from "../examTypes";

/** Change a draft exam cycle: name, type and dates. The academic session stays as it is. */
export function ExamCycleEditModal({
  tenantId,
  cycle,
  typeOptions,
  minDate,
  maxDate,
  onClose,
  onSaved,
}: {
  tenantId: string;
  cycle: ExamCycleRow;
  typeOptions: { value: string; label: string }[];
  minDate?: string;
  maxDate?: string;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [name, setName] = useState(cycle.cycle_name);
  const [cycleType, setCycleType] = useState(cycle.cycle_type);
  const [startDate, setStartDate] = useState(cycle.start_date);
  const [endDate, setEndDate] = useState(cycle.end_date);
  const { fieldErrors, formError, clearFieldError, handleApiError, clearAll } = useFormErrors();

  async function save() {
    clearAll();
    try {
      await api.put(`/api/tenants/${tenantId}/academic/exams/cycles/${cycle.exam_cycle_id}`, {
        name: name.trim(),
        cycleType,
        startDate,
        endDate,
        rowVersion: cycle.row_version,
      });
      onSaved();
    } catch (error) {
      handleApiError(error);
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title="Edit exam cycle"
      description={
        cycle.schedule_owner === "CONTROLLER"
          ? "This changes the exam of this college only."
          : "You can change a cycle until it is sent for approval."
      }
      submitLabel="Save changes"
      error={formError}
      onSubmit={save}
    >
      <div className="app-form-grid">
        <TextField
          id="edit-exam-name"
          label="Cycle name"
          required
          maxLength={120}
          value={name}
          error={fieldErrors.name}
          onChange={(e) => {
            setName(e.target.value);
            clearFieldError("name");
          }}
        />
        {cycle.schedule_owner !== "CONTROLLER" && (
          <SelectField
            id="edit-exam-type"
            label="Type"
            value={cycleType}
            error={fieldErrors.cycleType}
            options={typeOptions}
            onChange={(e) => setCycleType(e.target.value)}
          />
        )}
        <TextField
          id="edit-exam-start"
          label="Starts on"
          type="date"
          required
          min={minDate}
          max={maxDate}
          value={startDate}
          error={fieldErrors.startDate}
          onChange={(e) => {
            setStartDate(e.target.value);
            clearFieldError("startDate");
          }}
        />
        <TextField
          id="edit-exam-end"
          label="Ends on"
          type="date"
          required
          min={startDate || minDate}
          max={maxDate}
          value={endDate}
          error={fieldErrors.endDate}
          onChange={(e) => {
            setEndDate(e.target.value);
            clearFieldError("endDate");
          }}
        />
      </div>
    </FormModal>
  );
}

/** Change one paper of a draft cycle: day, time, marks and room. The subject stays as it is. */
export function ExamPaperEditModal({
  tenantId,
  cycle,
  paper,
  paperLabel,
  rooms,
  patterns,
  onClose,
  onSaved,
}: {
  tenantId: string;
  cycle: ExamCycleRow;
  paper: ExamPaperRow;
  paperLabel: string;
  rooms: ExamRoom[];
  patterns: ExamPattern[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const [examDate, setExamDate] = useState(paper.exam_date);
  const [startTime, setStartTime] = useState(paper.start_time.slice(0, 5));
  const [endTime, setEndTime] = useState(paper.end_time.slice(0, 5));
  const [maxMarks, setMaxMarks] = useState(String(paper.max_marks ?? ""));
  const [passMarks, setPassMarks] = useState(String(paper.pass_marks ?? ""));
  const [roomId, setRoomId] = useState(paper.room_id ?? "");
  const [patternId, setPatternId] = useState(paper.exam_pattern_id ?? "");
  const { fieldErrors, formError, setFieldError, clearFieldError, handleApiError, clearAll } =
    useFormErrors();

  async function save() {
    clearAll();
    const problem = checkPaper({ startTime, endTime, maxMarks, passMarks });
    if (problem) {
      setFieldError(problem.field, problem.message);
      return;
    }
    try {
      await api.put(`/api/tenants/${tenantId}/academic/exams/schedules/${paper.exam_schedule_id}`, {
        examDate,
        startTime,
        endTime,
        maxMarks: Number(maxMarks),
        passMarks: Number(passMarks),
        roomId: roomId || null,
        examPatternId: patternId || null,
        rowVersion: paper.row_version,
      });
      onSaved();
    } catch (error) {
      handleApiError(error);
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title={`Edit paper: ${paperLabel}`}
      description="Change the day, time, marks or room. To change the subject, delete this paper and add a new one."
      submitLabel="Save changes"
      error={formError}
      onSubmit={save}
    >
      <div className="app-form-grid">
        <TextField
          id="edit-paper-date"
          label="Exam date"
          type="date"
          required
          min={cycle.start_date}
          max={cycle.end_date}
          value={examDate}
          error={fieldErrors.examDate}
          onChange={(e) => {
            setExamDate(e.target.value);
            clearFieldError("examDate");
          }}
        />
        <SelectField
          id="edit-paper-room"
          label="Room (optional)"
          value={roomId}
          error={fieldErrors.roomId}
          options={[
            { value: "", label: "No room yet" },
            ...rooms.map((room) => ({ value: room.room_id, label: room.room_number })),
          ]}
          onChange={(e) => setRoomId(e.target.value)}
        />
        <TextField
          id="edit-paper-from"
          label="Starts"
          type="time"
          required
          value={startTime}
          error={fieldErrors.startTime}
          onChange={(e) => {
            setStartTime(e.target.value);
            clearFieldError("startTime");
            clearFieldError("endTime");
          }}
        />
        <TextField
          id="edit-paper-to"
          label="Ends"
          type="time"
          required
          value={endTime}
          error={fieldErrors.endTime}
          onChange={(e) => {
            setEndTime(e.target.value);
            clearFieldError("endTime");
          }}
        />
        <ExamPatternSelect
          id="edit-paper-pattern"
          patterns={patterns}
          value={patternId}
          current={
            paper.exam_pattern_id
              ? { id: paper.exam_pattern_id, name: paper.exam_pattern_name ?? "Current pattern" }
              : null
          }
          error={fieldErrors.examPatternId}
          onChange={(next) => {
            setPatternId(next);
            clearAll();
            const marks = patternMarks(patterns, next);
            if (marks) {
              setMaxMarks(marks.maxMarks);
              setPassMarks(marks.passMarks);
            }
          }}
        />
        <TextField
          id="edit-paper-max"
          label="Maximum marks"
          type="number"
          min="0.01"
          step="0.01"
          required
          disabled={Boolean(patternId)}
          value={maxMarks}
          error={fieldErrors.maxMarks}
          onChange={(e) => {
            setMaxMarks(e.target.value);
            clearFieldError("maxMarks");
            clearFieldError("passMarks");
          }}
        />
        <TextField
          id="edit-paper-pass"
          label="Pass marks"
          type="number"
          min="0"
          step="0.01"
          required
          disabled={Boolean(patternId)}
          value={passMarks}
          error={fieldErrors.passMarks}
          onChange={(e) => {
            setPassMarks(e.target.value);
            clearFieldError("passMarks");
          }}
        />
      </div>
    </FormModal>
  );
}
