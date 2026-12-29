import { useState } from "react";
import {
  Button,
  FormModal,
  MultiSelectField,
  Notice,
  SelectField,
  TextField,
} from "../../../design-system/components";
import { useFormErrors } from "../../../hooks";
import {
  examSetupApi,
  type NotMatched,
  type UniversityExamInput,
  type UniversityExamOptions,
} from "../api/examSetupApi";
import { checkPaper } from "../examPaperRules";

type PaperRow = {
  subjectCode: string;
  examDate: string;
  startTime: string;
  endTime: string;
  maxMarks: string;
  passMarks: string;
};
const EMPTY_PAPER: PaperRow = {
  subjectCode: "",
  examDate: "",
  startTime: "",
  endTime: "",
  maxMarks: "100",
  passMarks: "40",
};
const courseKey = (course: UniversityExamOptions["courses"][number]) =>
  `${course.programCode}/${course.semesterNumber}`;

/** Plan one exam for many colleges. What cannot be matched is shown before anything is saved. */
export function UniversityExamForm({
  tenantId,
  options,
  onClose,
  onSaved,
}: {
  tenantId: string;
  options: UniversityExamOptions;
  onClose: () => void;
  onSaved: (colleges: number) => void;
}) {
  const [name, setName] = useState("");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [course, setCourse] = useState("");
  const [colleges, setColleges] = useState<string[]>([]);
  const [papers, setPapers] = useState<PaperRow[]>([EMPTY_PAPER]);
  // What the server could not match, for exactly the values on screen; any change clears it.
  const [notMatched, setNotMatched] = useState<NotMatched[]>([]);
  const [matchedCount, setMatchedCount] = useState(0);
  const errors = useFormErrors();
  const chosen = options.courses.find((item) => courseKey(item) === course);
  const showProblems = notMatched.length > 0;

  const changed = (field: string) => {
    errors.clearFieldError(field);
    setNotMatched([]);
  };
  const changePaper = (index: number, patch: Partial<PaperRow>) => {
    setPapers((old) => old.map((row, i) => (i === index ? { ...row, ...patch } : row)));
    changed("papers");
  };

  async function save() {
    errors.clearAll();
    if (!chosen) return;
    if (colleges.length === 0) {
      errors.setFieldError("institutionIds", "Choose at least one college.");
      return;
    }
    for (const paper of papers) {
      const problem = checkPaper(paper);
      if (problem) {
        errors.setFieldError("papers", `${paper.subjectCode}: ${problem.message}`);
        return;
      }
    }
    const input: UniversityExamInput = {
      name: name.trim(),
      startDate,
      endDate,
      programCode: chosen.programCode,
      semesterNumber: chosen.semesterNumber,
      institutionIds: colleges,
      papers: papers.map((paper) => ({
        ...paper,
        maxMarks: Number(paper.maxMarks),
        passMarks: Number(paper.passMarks),
      })),
      // Only after the list was shown and the button says so.
      leaveOutUnmatched: showProblems,
    };
    try {
      if (!showProblems) {
        const answer = await examSetupApi.checkUniversityExam(tenantId, input);
        if (answer.notMatched.length > 0) {
          setNotMatched(answer.notMatched);
          setMatchedCount(answer.matched.length);
          return;
        }
      }
      onSaved((await examSetupApi.createUniversityExam(tenantId, input)).created.length);
    } catch (cause) {
      errors.handleApiError(cause);
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      size="lg"
      title="Plan a university exam"
      description="Colleges are matched by programme and semester, and papers by subject code. You see what does not match before anything is saved."
      submitLabel={
        showProblems && matchedCount > 0
          ? `Leave these out and create for ${matchedCount === 1 ? "1 college" : `${matchedCount} colleges`}`
          : "Check and create"
      }
      submitDisabled={showProblems && matchedCount === 0}
      error={errors.formError}
      onSubmit={save}
    >
      <div className="app-form-grid">
        <TextField
          id="university-exam-name"
          label="Exam name"
          required
          maxLength={120}
          placeholder="e.g. Semester end exam 2026"
          value={name}
          error={errors.fieldErrors.name}
          onChange={(e) => {
            setName(e.target.value);
            changed("name");
          }}
        />
        <SelectField
          id="university-exam-course"
          label="Programme and semester"
          required
          value={course}
          error={errors.fieldErrors.programCode}
          onChange={(e) => {
            setCourse(e.target.value);
            setPapers((old) => old.map((row) => ({ ...row, subjectCode: "" })));
            changed("programCode");
          }}
        >
          <option value="">Choose a programme and semester</option>
          {options.courses.map((item) => (
            <option key={courseKey(item)} value={courseKey(item)}>
              {`${item.programName} (${item.programCode}), semester ${item.semesterNumber}`}
            </option>
          ))}
        </SelectField>
        <TextField
          id="university-exam-start"
          label="Starts on"
          type="date"
          required
          value={startDate}
          error={errors.fieldErrors.startDate}
          onChange={(e) => {
            setStartDate(e.target.value);
            changed("startDate");
          }}
        />
        <TextField
          id="university-exam-end"
          label="Ends on"
          type="date"
          required
          min={startDate}
          value={endDate}
          error={errors.fieldErrors.endDate}
          onChange={(e) => {
            setEndDate(e.target.value);
            changed("endDate");
          }}
        />
      </div>
      <MultiSelectField
        id="university-exam-colleges"
        label="Colleges"
        required
        options={options.colleges.map((item) => ({
          value: item.institutionId,
          label: item.institutionName,
        }))}
        selected={colleges}
        onChange={(next) => {
          setColleges(next);
          changed("institutionIds");
        }}
      />
      {errors.fieldErrors.institutionIds && (
        <Notice tone="danger">{errors.fieldErrors.institutionIds}</Notice>
      )}
      <div className="app-inline-actions">
        <Button
          type="button"
          size="sm"
          variant="tertiary"
          disabled={colleges.length === options.colleges.length}
          onClick={() => {
            setColleges(options.colleges.map((item) => item.institutionId));
            changed("institutionIds");
          }}
        >
          Choose all colleges
        </Button>
      </div>
      <fieldset className="app-stack">
        <legend>Papers</legend>
        {errors.fieldErrors.papers && <Notice tone="danger">{errors.fieldErrors.papers}</Notice>}
        {papers.map((paper, index) => (
          <div key={index} className="app-stack" role="group" aria-label={`Paper ${index + 1}`}>
            <div className="app-form-grid">
              <SelectField
                id={`university-paper-subject-${index}`}
                label={`Subject, paper ${index + 1}`}
                required
                disabled={!chosen}
                value={paper.subjectCode}
                hint={chosen ? undefined : "Choose the programme and semester first."}
                onChange={(e) => changePaper(index, { subjectCode: e.target.value })}
              >
                <option value="">Choose a subject</option>
                {(chosen?.subjects ?? []).map((item) => (
                  <option
                    key={item.subjectCode}
                    value={item.subjectCode}
                    disabled={papers.some(
                      (row, i) => i !== index && row.subjectCode === item.subjectCode,
                    )}
                  >
                    {`${item.subjectName} (${item.subjectCode})`}
                  </option>
                ))}
              </SelectField>
              <TextField
                id={`university-paper-date-${index}`}
                label={`Exam date, paper ${index + 1}`}
                type="date"
                required
                min={startDate}
                max={endDate}
                value={paper.examDate}
                onChange={(e) => changePaper(index, { examDate: e.target.value })}
              />
              <TextField
                id={`university-paper-from-${index}`}
                label={`Starts, paper ${index + 1}`}
                type="time"
                required
                value={paper.startTime}
                onChange={(e) => changePaper(index, { startTime: e.target.value })}
              />
              <TextField
                id={`university-paper-to-${index}`}
                label={`Ends, paper ${index + 1}`}
                type="time"
                required
                value={paper.endTime}
                onChange={(e) => changePaper(index, { endTime: e.target.value })}
              />
              <TextField
                id={`university-paper-max-${index}`}
                label={`Maximum marks, paper ${index + 1}`}
                type="number"
                required
                min="0.01"
                step="0.01"
                value={paper.maxMarks}
                onChange={(e) => changePaper(index, { maxMarks: e.target.value })}
              />
              <TextField
                id={`university-paper-pass-${index}`}
                label={`Pass marks, paper ${index + 1}`}
                type="number"
                required
                min="0"
                step="0.01"
                value={paper.passMarks}
                onChange={(e) => changePaper(index, { passMarks: e.target.value })}
              />
            </div>
            {papers.length > 1 && (
              <div className="app-inline-actions">
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  onClick={() => {
                    setPapers((old) => old.filter((_, i) => i !== index));
                    changed("papers");
                  }}
                >
                  {`Remove paper ${index + 1}`}
                </Button>
              </div>
            )}
          </div>
        ))}
        <div className="app-inline-actions">
          <Button
            type="button"
            size="sm"
            variant="secondary"
            disabled={papers.length >= (chosen?.subjects.length ?? 1)}
            onClick={() => {
              // The times and marks usually repeat, so only the subject and day are left empty.
              setPapers((old) => [
                ...old,
                { ...old[old.length - 1], subjectCode: "", examDate: "" },
              ]);
              changed("papers");
            }}
          >
            Add a paper
          </Button>
        </div>
      </fieldset>
      {/* Next to the button that acts on it, so it is seen without scrolling back up. */}
      <div aria-live="polite">
        {showProblems && (
          <Notice tone="warning">
            <p>
              Nothing is saved yet.{" "}
              {matchedCount > 0
                ? "These could not be matched:"
                : "No college could be matched. Change the form and try again:"}
            </p>
            <ul>
              {notMatched.map((item) => (
                <li key={`${item.institutionId}-${item.subjectCode ?? ""}`}>
                  {`${item.institutionName}: ${item.reason}`}
                </li>
              ))}
            </ul>
          </Notice>
        )}
      </div>
    </FormModal>
  );
}
