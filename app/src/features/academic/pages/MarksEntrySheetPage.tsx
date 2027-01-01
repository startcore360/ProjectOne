import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import {
  ConfirmDialog,
  Form,
  Button,
  CheckboxField,
  DataTable,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { ExaminerMarksPanel } from "../components/ExaminerMarksPanel";
import { ExternalMarksUploadPanel } from "../components/ExternalMarksUploadPanel";
import { useAcademicLookups } from "../hooks/useAcademicLookups";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import "./MarksEntrySheetPage.css";

// Retest 22 Dec (school results): a school paper goes for approval section by section (MARKS_SCHOOL):
// the section's Class Teacher reviews it, then the Principal approves it in Approvals. UD-47: a college paper goes the
// same way to the Head of Department, then the Principal.
type SectionApproval = {
  sectionId: string;
  sectionLabel: string;
  students: number;
  missingMarks: number;
  /** College only: marks still with an external examiner from before UD-47. */
  withExaminer?: number;
  source?: "TEACHER" | "EXTERNAL" | null;
  status: "NOT_SUBMITTED" | "SUBMITTED" | "APPROVED" | "REJECTED";
  waitingFor?: string | null;
  reason?: string | null;
};
type SentBackPaper = {
  exam_paper_submission_id: string;
  exam_schedule_id: string;
  exam_cycle_id: string;
  cycle_name?: string | null;
  subject_name?: string | null;
  class_name?: string | null;
  section_name?: string | null;
  reason?: string | null;
  decided_by?: string | null;
  source?: "TEACHER" | "EXTERNAL" | null;
};
/** A paper with a pattern is marked part by part; the server works out the total. */
type PaperPart = {
  componentId: string;
  name: string;
  isInternal?: boolean;
  maxMarks: number;
  passMarks?: number | null;
};
type PartMarks = Record<string, string>;
type StoredMark = { marks: string; parts: PartMarks; absent: boolean };
type SheetRow = {
  student_profile_id: string;
  student_name: string;
  student_code?: string | null;
  marks: string;
  parts: PartMarks;
  absent: boolean;
  status?: string | null;
  saved?: boolean;
  error?: string;
  /** What the server holds for this student, so typed changes that are not saved can be found. */
  stored: StoredMark;
};
type CycleRow = {
  exam_cycle_id: string;
  cycle_name: string;
  status?: string;
  approval_required?: boolean;
};
type ScheduleRow = {
  exam_schedule_id: string;
  exam_date: string;
  course_offering_id: string;
  subject_name?: string | null;
  class_name?: string | null;
  /** RT-02d: false when the server would refuse this caller's marks for the paper (not their subject). */
  can_enter_marks?: boolean | null;
  /** EX-14: false until the day of the exam. */
  marks_open?: boolean | null;
};

const TWO_DECIMALS = /^\d+(\.\d{1,2})?$/;
/** EX-16: 37.555 used to be rounded without a word. The server refuses it too. */
function marksProblem(value: string, max: number | null): string {
  const number = Number(value);
  if (Number.isNaN(number) || number < 0 || (max != null && number > max))
    return max != null ? `Enter a number from 0 to ${max}.` : "Enter a valid number.";
  if (!TWO_DECIMALS.test(value.trim())) return "Use at most two decimal places, for example 37.55.";
  return "";
}

/** The first problem in the part marks, or "" when every part has a valid mark. */
function partsProblem(parts: PaperPart[], marks: PartMarks): string {
  for (const part of parts) {
    const value = marks[part.componentId] ?? "";
    const problem =
      value.trim() === ""
        ? "Enter the marks of every part."
        : marksProblem(value, Number(part.maxMarks));
    if (problem) return `${part.name}: ${problem}`;
  }
  return "";
}
const partsEmpty = (parts: PaperPart[], marks: PartMarks) =>
  parts.every((part) => (marks[part.componentId] ?? "").trim() === "");
/** Added in hundredths, so 0.1 + 0.2 shows 0.3. */
function partsTotal(parts: PaperPart[], marks: PartMarks): number {
  return (
    parts.reduce((sum, part) => sum + Math.round((Number(marks[part.componentId]) || 0) * 100), 0) /
    100
  );
}
const sameMark = (a = "", b = "") =>
  a.trim() === "" || b.trim() === "" ? a.trim() === b.trim() : Number(a) === Number(b);
/** TCH-02: true when the row shows something other than what is saved. */
function rowUnsaved(row: SheetRow, parts: PaperPart[]): boolean {
  if (row.absent !== row.stored.absent) return true;
  if (row.absent) return false;
  return parts.length > 0
    ? parts.some((part) => !sameMark(row.parts[part.componentId], row.stored.parts[part.componentId]))
    : !sameMark(row.marks, row.stored.marks);
}
const partsPayload = (parts: PaperPart[], marks: PartMarks, absent: boolean) =>
  parts.length === 0
    ? {}
    : {
        parts: absent
          ? []
          : parts.map((part) => ({
              componentId: part.componentId,
              marks: Number(marks[part.componentId]),
            })),
      };

export default function MarksEntrySheetPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const toast = useFeedback();
  const { can } = useTenantAccess();
  // The Examination Clerk uploads outside marks but does not enter marks.
  const uploadsMarks = can("MARKS_EXTERNAL_UPLOAD");
  const uploadOnly = uploadsMarks && !can("MARKS_ENTER");
  const { confirm, dialog } = useConfirm();
  const { institutions, loading: institutionsLoading } = useInstitutions(tenantId);
  const [chosenInstitutionId, setInstitutionId] = useState("");
  // BLK-06 (retest 22 Dec): the Principal's approval queue only loads once an institution is chosen, so a
  // single-school tenant saw an empty page. With exactly one institution it is chosen automatically.
  const institutionId =
    chosenInstitutionId || (institutions?.length === 1 ? institutions[0].institutionId : "");
  const [cycles, setCycles] = useState<CycleRow[]>([]);
  const [cyclesLoading, setCyclesLoading] = useState(false);
  const [cycleId, setCycleId] = useState("");
  const [schedules, setSchedules] = useState<ScheduleRow[]>([]);
  const [scheduleId, setScheduleId] = useState("");
  const [studentId, setStudentId] = useState("");
  const [marks, setMarks] = useState("");
  const [absent, setAbsent] = useState(false);
  const [parts, setParts] = useState<PaperPart[]>([]);
  const [partMarks, setPartMarks] = useState<PartMarks>({});
  // TCH-02: something was typed for the chosen student and is not saved yet.
  const [entryChanged, setEntryChanged] = useState(false);
  const [droppedNote, setDroppedNote] = useState("");
  const [confirmReload, setConfirmReload] = useState(false);
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);
  const [approval, setApproval] = useState<SectionApproval[] | null>(null);
  const [approvalError, setApprovalError] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [sentBack, setSentBack] = useState<SentBackPaper[]>([]);
  // "Correct" on a sent-back paper: the paper to pick once that cycle's papers have loaded.
  const pendingScheduleRef = useRef("");
  // UX-28: class grid - fill the whole class at once.
  const [sheetRows, setSheetRows] = useState<SheetRow[]>([]);
  // BLK-05 (retest 22 Dec): the single-entry student list used to search the whole school. Once a paper is
  // chosen it now lists only that paper's class (same guarded /marks-sheet list the class grid uses).
  // null = no paper chosen yet (the school-wide search is shown). Retest 22 Dec evening: when the server refuses
  // the paper's class list (for example a teacher who does not teach that subject) the page used to fall back to
  // the whole school, so all students showed again. Now it shows the reason and offers no students.
  const [paperStudents, setPaperStudents] = useState<{ id: string; label: string }[] | null>(null);
  const [paperStudentsError, setPaperStudentsError] = useState("");
  const [sheetMax, setSheetMax] = useState<number | null>(null);
  const [sheetBusy, setSheetBusy] = useState(false);
  const [sheetError, setSheetError] = useState("");
  const [sheetSaved, setSheetSaved] = useState("");
  const [sheetLoaded, setSheetLoaded] = useState(false);
  const [lookupNote, setLookupNote] = useState("");
  const scopeRef = useRef(0);
  // While marks are saved or the class list loads, the paper and the marks cannot be changed: a late answer
  // would put one paper's marks under another.
  const working = busy || sheetBusy;
  const approvalRequest = useRef(0);
  const { offeringOptions } = useAcademicLookups(tenantId, institutionId, ["offerings"]);

  // Exam cycles of the chosen institution. A late answer for a previous choice is dropped.
  useEffect(() => {
    scopeRef.current += 1;
    const scope = scopeRef.current;
    setCycles([]);
    setCycleId("");
    setSchedules([]);
    setScheduleId("");
    setLookupNote("");
    if (!tenantId || !institutionId) return;
    setCyclesLoading(true);
    api
      .get<CycleRow[]>(`/api/tenants/${tenantId}/academic/exams/cycles`, {
        params: { institutionId },
      })
      .then((response) => {
        // EX-13: where the timetable needs approval, marks start only after it is approved.
        if (scope === scopeRef.current)
          setCycles(
            response.data.filter(
              (item) =>
                !item.approval_required ||
                !["DRAFT", "PENDING_APPROVAL"].includes(item.status ?? ""),
            ),
          );
      })
      .catch(() => {
        if (scope === scopeRef.current)
          setLookupNote("Exam cycles could not be loaded. Try choosing the institution again.");
      })
      .finally(() => {
        if (scope === scopeRef.current) setCyclesLoading(false);
      });
  }, [tenantId, institutionId]);

  useEffect(() => {
    const scope = scopeRef.current;
    setSchedules([]);
    setScheduleId("");
    if (!tenantId || !cycleId) return;
    api
      .get<ScheduleRow[]>(`/api/tenants/${tenantId}/academic/exams/cycles/${cycleId}/schedules`)
      .then((response) => {
        if (scope !== scopeRef.current) return;
        setSchedules(response.data);
        const wanted = pendingScheduleRef.current;
        pendingScheduleRef.current = "";
        if (wanted && response.data.some((item) => item.exam_schedule_id === wanted))
          setScheduleId(wanted);
      })
      .catch(() => {
        if (scope === scopeRef.current)
          setLookupNote("The exam papers could not be loaded. Try choosing the cycle again.");
      });
  }, [tenantId, cycleId]);

  // UD-47: school marks go to the Class Teacher and the Principal, college marks to the Head of Department and the
  // Principal. The institution's type decides the wording.
  const selectedInstitution = institutions?.find((item) => item.institutionId === institutionId);
  const isSchool = selectedInstitution?.institutionType === "SCHOOL";
  const isCollege = selectedInstitution?.institutionType === "COLLEGE";
  const approvalReady = isSchool || isCollege;

  // Where each section of the chosen paper stands in the approval chain.
  const loadApproval = useCallback(() => {
    approvalRequest.current += 1;
    const request = approvalRequest.current;
    setApprovalError("");
    if (!tenantId || !scheduleId || !approvalReady) {
      setApproval(null);
      return;
    }
    api
      .get<{ sections: SectionApproval[] }>(
        `/api/tenants/${tenantId}/academic/exams/schedules/${scheduleId}/approval-status`,
      )
      .then((response) => {
        if (request === approvalRequest.current) setApproval(response.data.sections ?? []);
      })
      .catch((error) => {
        if (request !== approvalRequest.current) return;
        setApproval(null);
        setApprovalError(getApiErrorMessage(error));
      });
  }, [tenantId, scheduleId, approvalReady]);

  useEffect(() => {
    loadApproval();
  }, [loadApproval]);

  // Papers this teacher sent that an approver sent back, with the reason. Empty for anyone else.
  const loadSentBack = useCallback(() => {
    if (!tenantId) return;
    api
      .get<SentBackPaper[]>(`/api/tenants/${tenantId}/academic/exams/papers/sent-back-to-me`)
      .then((response) => setSentBack(response.data ?? []))
      .catch(() => setSentBack([]));
  }, [tenantId]);

  useEffect(() => {
    loadSentBack();
  }, [loadSentBack]);

  // TCH-01: a mark belongs to one student. It used to stay in the box when another student was chosen,
  // and was then saved for the wrong student.
  function chooseStudent(id: string) {
    setStudentId(id);
    setMarks("");
    setAbsent(false);
    setPartMarks({});
    setEntryChanged(false);
    setDroppedNote("");
    setFormError("");
  }

  function openSentBack(row: SentBackPaper) {
    chooseStudent("");
    if (row.exam_cycle_id === cycleId) {
      setScheduleId(row.exam_schedule_id);
    } else {
      pendingScheduleRef.current = row.exam_schedule_id;
      setCycleId(row.exam_cycle_id);
    }
  }

  async function submitForApproval() {
    if (!tenantId || !scheduleId || unsavedStudents.length > 0) return;
    const ok = await confirm({
      title: "Send this paper for approval?",
      message: `Each section goes to ${isSchool ? "its class teacher to review" : "the Head of Department"}, then to the Principal${isSchool ? "" : " (or the person who approves when there is no Principal)"}. You cannot change these marks while they wait. If they are sent back, you can correct them.`,
      confirmLabel: "Send for approval",
      confirmTone: "primary",
    });
    if (!ok) return;
    setSubmitting(true);
    setApprovalError("");
    try {
      const response = await api.post<{ message: string }>(
        `/api/tenants/${tenantId}/academic/exams/schedules/${scheduleId}/submit-for-approval`,
      );
      toast.success(response.data.message ?? "Sent for approval.");
      loadApproval();
      loadSentBack();
    } catch (error) {
      setApprovalError(toast.formError(error, "The paper could not be sent for approval."));
    } finally {
      setSubmitting(false);
    }
  }

  const canSubmitPaper = (approval ?? []).some(
    (row) => row.status === "NOT_SUBMITTED" || row.status === "REJECTED",
  );

  const offeringLabel = new Map(offeringOptions.map((item) => [item.id, item.label]));
  const chosenPaper = schedules.find((item) => item.exam_schedule_id === scheduleId);
  const marksClosed = Boolean(
    chosenPaper &&
    (chosenPaper.marks_open === false || chosenPaper.exam_date > getLocalDateString()),
  );
  const hasParts = parts.length > 0;
  const marksMissing = !absent && (hasParts ? partsEmpty(parts, partMarks) : marks.trim() === "");
  const marksError =
    absent || marksMissing
      ? ""
      : hasParts
        ? partsProblem(parts, partMarks)
        : marksProblem(marks, sheetMax);
  const disabledReason = !institutionId
    ? "Choose an institution first."
    : !scheduleId
      ? "Choose the exam paper."
      : marksClosed
        ? `Marks open on ${formatDay(chosenPaper?.exam_date)}.`
        : !studentId
          ? "To save one mark, choose a student."
          : marksMissing
            ? "Enter the marks, or tick Student absent."
            : marksError;

  // TCH-02: only saved marks go to the approver, so sending waits until nothing on the screen is unsaved.
  const unsavedStudents = [
    ...new Set([
      ...(entryChanged && !marksMissing
        ? [paperStudents?.find((item) => item.id === studentId)?.label ?? "the student above"]
        : []),
      ...sheetRows
        .filter((row) => rowUnsaved(row, parts))
        .map((row) => [row.student_name, row.student_code].filter(Boolean).join(" · ")),
    ]),
  ];
  const unsavedInList = sheetRows.filter((row) => rowUnsaved(row, parts)).length;
  const unsavedNames =
    unsavedStudents.slice(0, 3).join(", ") +
    (unsavedStudents.length > 3 ? ` and ${unsavedStudents.length - 3} more` : "");

  async function enter(event: FormEvent) {
    event.preventDefault();
    if (!tenantId || working || disabledReason) return;
    setBusy(true);
    setFormError("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/exams/marks`, {
        examScheduleId: scheduleId,
        studentProfileId: studentId,
        marksObtained: absent ? null : hasParts ? partsTotal(parts, partMarks) : Number(marks),
        isAbsent: absent,
        externalExaminerUserId: null,
        ...partsPayload(parts, partMarks, absent),
      });
      // Keep the class list in step, or "Save all marks" would put the older mark back.
      const stored: StoredMark = {
        marks: absent || hasParts ? "" : marks,
        parts: absent ? {} : partMarks,
        absent,
      };
      setSheetRows((rows) =>
        rows.map((row) =>
          row.student_profile_id === studentId
            ? { ...row, ...stored, stored, status: "ENTERED", saved: true, error: undefined }
            : row,
        ),
      );
      // Empty the form: a saved mark left here could be saved again over a newer one from the class list.
      chooseStudent("");
      toast.success("Marks saved. When every student has marks, send the paper for approval.");
      loadApproval();
    } catch (error) {
      setFormError(toast.formError(error, "The marks could not be saved."));
    } finally {
      setBusy(false);
    }
  }

  // UX-28: reset the grid whenever the chosen paper changes, so one paper's marks never show under another.
  useEffect(() => {
    setSheetRows([]);
    setSheetMax(null);
    setSheetError("");
    setSheetSaved("");
    setSheetLoaded(false);
    // EX-15: the last paper's student and mark must never be saved under the new paper.
    chooseStudent("");
    setParts([]);
  }, [scheduleId]);

  useEffect(() => {
    if (!tenantId || !scheduleId || uploadOnly) return;
    let current = true;
    api
      .get(`/api/tenants/${tenantId}/academic/exams/schedules/${scheduleId}/marks-sheet`)
      .then((response) => {
        if (!current) return;
        setPaperStudentsError("");
        setSheetMax(response.data.maxMarks != null ? Number(response.data.maxMarks) : null);
        setParts(response.data.parts ?? []);
        setPaperStudents(
          (response.data.students ?? []).map((s: Record<string, unknown>) => ({
            id: String(s.student_profile_id),
            label: [s.student_name, s.student_code].filter(Boolean).join(" · "),
          })),
        );
      })
      .catch((error) => {
        if (!current) return;
        setPaperStudents([]);
        setPaperStudentsError(getApiErrorMessage(error));
      });
    return () => {
      current = false;
      setPaperStudents(null);
      setPaperStudentsError("");
    };
  }, [tenantId, scheduleId, uploadOnly]);

  // UX-28: load every student of the paper's class with their current mark.
  async function loadSheet() {
    if (!tenantId || !scheduleId) return;
    setSheetBusy(true);
    setSheetError("");
    setSheetSaved("");
    try {
      const response = await api.get(
        `/api/tenants/${tenantId}/academic/exams/schedules/${scheduleId}/marks-sheet`,
      );
      setSheetMax(response.data.maxMarks != null ? Number(response.data.maxMarks) : null);
      setParts(response.data.parts ?? []);
      setSheetRows(
        (response.data.students ?? []).map((s: Record<string, unknown>) => {
          const stored: StoredMark = {
            marks: s.marks_obtained != null ? String(s.marks_obtained) : "",
            parts: Object.fromEntries(
              Object.entries((s.parts as Record<string, number | null> | undefined) ?? {}).map(
                ([id, value]) => [id, value != null ? String(value) : ""],
              ),
            ),
            absent: Boolean(s.is_absent),
          };
          return {
            student_profile_id: String(s.student_profile_id),
            student_name: String(s.student_name ?? ""),
            student_code: (s.student_code as string | null) ?? null,
            ...stored,
            stored,
            status: (s.status as string | null) ?? null,
          };
        }),
      );
      setSheetLoaded(true);
    } catch (error) {
      setSheetError(
        toast.formError(
          error,
          "The class list could not be loaded. Check the exam paper and your access, then try again.",
        ),
      );
      setSheetRows([]);
      setSheetLoaded(false);
    } finally {
      setSheetBusy(false);
    }
  }

  const sheetRowLocked = (status?: string | null) =>
    Boolean(status) && !["ENTERED", "REJECTED"].includes(status as string);

  const updateSheetRow = (id: string, patch: Partial<SheetRow>) =>
    setSheetRows((rows) => rows.map((r) => (r.student_profile_id === id ? { ...r, ...patch } : r)));

  // UX-28: save every editable row that has a mark (or Absent). Each row reuses the single-mark endpoint,
  // so the same class/subject guards apply. Per-row errors stay on the row; the rest still save.
  async function saveSheet() {
    if (!tenantId || !scheduleId) return;
    setSheetBusy(true);
    setSheetError("");
    setSheetSaved("");
    const next = [...sheetRows];
    let savedCount = 0;
    for (let i = 0; i < next.length; i += 1) {
      const row = next[i];
      if (sheetRowLocked(row.status)) continue;
      if (!row.absent && (hasParts ? partsEmpty(parts, row.parts) : row.marks.trim() === "")) {
        // A saved mark that was emptied is not removed on the server, so say so instead of skipping it.
        next[i] = {
          ...row,
          error: rowUnsaved(row, parts)
            ? "The saved mark was not removed. Enter a mark, or tick Absent."
            : undefined,
        };
        continue;
      }
      const value = row.absent ? null : hasParts ? partsTotal(parts, row.parts) : Number(row.marks);
      const problem = row.absent
        ? ""
        : hasParts
          ? partsProblem(parts, row.parts)
          : marksProblem(row.marks, sheetMax);
      if (problem) {
        next[i] = { ...row, saved: false, error: problem };
        continue;
      }
      try {
        await api.post(`/api/tenants/${tenantId}/academic/exams/marks`, {
          examScheduleId: scheduleId,
          studentProfileId: row.student_profile_id,
          marksObtained: value,
          isAbsent: row.absent,
          externalExaminerUserId: null,
          ...partsPayload(parts, row.parts, row.absent),
        });
        next[i] = {
          ...row,
          status: "ENTERED",
          saved: true,
          error: undefined,
          stored: { marks: row.marks, parts: row.parts, absent: row.absent },
        };
        savedCount += 1;
      } catch (error) {
        next[i] = {
          ...row,
          saved: false,
          error: toast.formError(error, "This student's marks could not be saved."),
        };
      }
    }
    setSheetRows(next);
    // AC-21: a partly saved class must not read as a full success.
    const failed = next.filter((row) => row.error).map((row) => row.student_name);
    if (failed.length > 0) {
      setSheetError(
        `${failed.length} student${failed.length === 1 ? "" : "s"} not saved: ${failed.slice(0, 3).join(", ")}${failed.length > 3 ? ` and ${failed.length - 3} more` : ""}. See the note on each row.`,
      );
    }
    if (savedCount > 0) {
      setSheetSaved(
        `${savedCount} student${savedCount === 1 ? "" : "s"} saved. When every student has marks, send the paper for approval.`,
      );
      loadApproval();
    } else if (failed.length === 0) {
      setSheetError(
        "No marks were saved. Enter a mark or tick Absent for at least one student, then try again.",
      );
    }
    setSheetBusy(false);
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Marks entry & approval"
        description={
          isSchool
            ? "Enter students’ marks for an exam, then send the paper for approval. The class teacher reviews it, then the Principal approves it in Approvals."
            : uploadOnly
              ? "Upload marks that come from outside the college. The Head of Department approves them, then the Principal, or the person who approves when there is no Principal."
              : "Enter students’ marks for an exam, then send the paper for approval. The Head of Department approves it, then the Principal, or the person who approves when there is no Principal."
        }
      />
      <Panel
        title={uploadOnly ? "Choose the exam paper" : "Enter marks"}
        description={
          uploadOnly
            ? "Choose the paper the marks are for."
            : "Choose the exam paper and the student, then save the marks."
        }
      >
        <Form onSubmit={enter} className="app-form" noValidate>
          {formError && (
            <Notice tone="danger" onDismiss={() => setFormError("")}>
              {formError}
            </Notice>
          )}
          {lookupNote && <Notice tone="warning">{lookupNote}</Notice>}
          {droppedNote && <Notice tone="warning">{droppedNote}</Notice>}
          {marksClosed && (
            <Notice tone="warning">
              This exam is on {formatDay(chosenPaper?.exam_date)}. Marks can be entered from that
              day.
            </Notice>
          )}
          <div className="app-form-grid">
            <InstitutionPicker
              id="marks-institution"
              disabled={working}
              institutions={institutions}
              loading={institutionsLoading}
              value={institutionId}
              onChange={(next) => {
                setInstitutionId(next);
                setStudentId("");
              }}
            />
            <SelectField
              id="marks-cycle"
              label="Exam cycle"
              required
              value={cycleId}
              disabled={working || !institutionId || cycles.length === 0}
              onChange={(e) => setCycleId(e.target.value)}
              hint={
                institutionId && !cyclesLoading && cycles.length === 0
                  ? "No approved exam cycles yet. Create one under Exams and have its timetable approved."
                  : undefined
              }
            >
              <option value="">
                {cyclesLoading ? "Loading exam cycles…" : "Choose an exam cycle"}
              </option>
              {cycles.map((item) => (
                <option key={item.exam_cycle_id} value={item.exam_cycle_id}>
                  {item.cycle_name}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="marks-schedule"
              label="Exam paper"
              required
              value={scheduleId}
              disabled={working || !cycleId || schedules.length === 0}
              onChange={(e) => setScheduleId(e.target.value)}
              hint={
                cycleId && schedules.length === 0
                  ? "No papers are scheduled in this cycle."
                  : !uploadOnly &&
                      schedules.length > 0 &&
                      schedules.every((item) => item.can_enter_marks === false)
                    ? "You are not allocated to teach any paper in this cycle. Ask the School Admin to allocate your subjects."
                    : undefined
              }
            >
              <option value="">Choose a paper</option>
              {schedules.map((item) => {
                // RT-02d: a paper the teacher does not teach stays visible but cannot be picked.
                const notYours = !uploadOnly && item.can_enter_marks === false;
                return (
                  <option
                    key={item.exam_schedule_id}
                    value={item.exam_schedule_id}
                    disabled={notYours && item.exam_schedule_id !== scheduleId}
                  >
                    {[
                      item.subject_name ?? offeringLabel.get(item.course_offering_id) ?? "Subject",
                      item.class_name,
                      formatDay(item.exam_date),
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                    {notYours ? " (not your subject)" : ""}
                  </option>
                );
              })}
            </SelectField>
            {!uploadOnly && (
              <>
                <SelectField
                  id="marks-student"
                  label="Student"
                  value={studentId}
                  onChange={(event) => {
                    const previous = paperStudents?.find((item) => item.id === studentId)?.label;
                    const dropped = entryChanged && !marksMissing && previous;
                    chooseStudent(event.target.value);
                    if (dropped)
                      setDroppedNote(
                        `The mark typed for ${previous} was not saved. Choose that student again to enter it.`,
                      );
                  }}
                  required
                  disabled={working || !paperStudents || Boolean(paperStudentsError)}
                  error={paperStudentsError || undefined}
                  options={[
                    {
                      value: "",
                      label: !paperStudents
                        ? "Choose the exam paper first"
                        : paperStudentsError
                          ? "Students could not be listed for this paper"
                          : paperStudents.length
                            ? "Choose a student from this class"
                            : "No students in this class",
                    },
                    ...(paperStudents ?? []).map((item) => ({ value: item.id, label: item.label })),
                  ]}
                />
                {hasParts ? (
                  parts.map((part) => (
                    <TextField
                      key={part.componentId}
                      id={`marks-part-${part.componentId}`}
                      label={`${part.name} (out of ${Number(part.maxMarks)})`}
                      type="number"
                      min="0"
                      step="0.01"
                      disabled={working || absent || marksClosed}
                      error={
                        (partMarks[part.componentId] ?? "").trim() === ""
                          ? undefined
                          : marksProblem(partMarks[part.componentId], Number(part.maxMarks)) ||
                            undefined
                      }
                      value={partMarks[part.componentId] ?? ""}
                      onChange={(e) => {
                        setPartMarks((all) => ({ ...all, [part.componentId]: e.target.value }));
                        setEntryChanged(true);
                      }}
                    />
                  ))
                ) : (
                  <TextField
                    id="marks-obtained"
                    label="Marks obtained"
                    type="number"
                    min="0"
                    step="0.01"
                    disabled={working || absent || marksClosed}
                    error={marksError || undefined}
                    value={marks}
                    onChange={(e) => {
                      setMarks(e.target.value);
                      setEntryChanged(true);
                    }}
                  />
                )}
                <CheckboxField
                  id="marks-absent"
                  label="Student absent"
                  checked={absent}
                  disabled={working || marksClosed}
                  onChange={(e) => {
                    setAbsent(e.target.checked);
                    setEntryChanged(true);
                  }}
                />
              </>
            )}
          </div>
          {!uploadOnly && (
            <div className="app-inline-actions timetable-form-actions">
              {hasParts && !absent && !marksMissing && (
                <span role="status">
                  Total: {partsTotal(parts, partMarks)}
                  {sheetMax != null ? ` / ${sheetMax}` : ""}
                </span>
              )}
              {disabledReason && (
                <span className="app-hint" role="status">
                  {disabledReason}
                </span>
              )}
              <Button type="submit" busy={busy} disabled={working || Boolean(disabledReason)}>
                Save marks
              </Button>
            </div>
          )}
        </Form>
      </Panel>
      <ConfirmDialog
        isOpen={confirmReload}
        onClose={() => setConfirmReload(false)}
        onConfirm={() => {
          setConfirmReload(false);
          void loadSheet();
        }}
        title="Reload the class list?"
        message={`Marks for ${unsavedInList} student${unsavedInList === 1 ? " are" : "s are"} not saved. Reloading removes them and shows the saved marks.`}
        confirmLabel="Reload and lose changes"
        cancelLabel="Keep my marks"
      />
      {approvalReady && !uploadOnly && scheduleId && !marksClosed && (
        <Panel
          title="Fill the whole class"
          description="Load every student in this paper's class and enter all their marks on one screen."
          action={
            <Button
              type="button"
              variant="secondary"
              busy={sheetBusy && !sheetLoaded}
              disabled={working}
              onClick={() => (unsavedInList > 0 ? setConfirmReload(true) : void loadSheet())}
            >
              {sheetLoaded ? "Reload class list" : "Load class list"}
            </Button>
          }
        >
          {sheetError && (
            <Notice tone="danger" onDismiss={() => setSheetError("")}>
              {sheetError}
            </Notice>
          )}
          {sheetSaved && (
            <Notice tone="success" onDismiss={() => setSheetSaved("")}>
              {sheetSaved}
            </Notice>
          )}
          {sheetLoaded && sheetRows.length === 0 && !sheetBusy && (
            <Notice tone="info">No students are enrolled in this paper's class yet.</Notice>
          )}
          {sheetRows.length > 0 && (
            <>
              <p className="app-hint">
                {sheetMax != null ? `Maximum marks: ${sheetMax}.` : ""} Enter a mark or tick Absent
                for each student. Marks that are already approved or with an examiner cannot be
                changed here.
              </p>
              <div className="app-table-wrap">
                <table className="app-table marks-sheet-grid">
                  <thead>
                    <tr>
                      <th scope="col">Student</th>
                      {hasParts ? (
                        <>
                          {parts.map((part) => (
                            <th key={part.componentId} scope="col">
                              {part.name} / {Number(part.maxMarks)}
                            </th>
                          ))}
                          <th scope="col">Total</th>
                        </>
                      ) : (
                        <th scope="col">Marks</th>
                      )}
                      <th scope="col">Absent</th>
                      <th scope="col">Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {sheetRows.map((row) => {
                      const locked = sheetRowLocked(row.status);
                      return (
                        <tr key={row.student_profile_id}>
                          <td className="marks-sheet-grid__student">
                            {row.student_name}
                            {row.student_code ? (
                              <span className="app-hint"> · {row.student_code}</span>
                            ) : null}
                          </td>
                          {hasParts ? (
                            <>
                              {parts.map((part) => (
                                <td
                                  key={part.componentId}
                                  data-label={`${part.name} / ${Number(part.maxMarks)}`}
                                >
                                  <TextField
                                    id={`sheet-marks-${row.student_profile_id}-${part.componentId}`}
                                    label={`${part.name} for ${row.student_name}`}
                                    type="number"
                                    min="0"
                                    step="0.01"
                                    value={row.parts[part.componentId] ?? ""}
                                    disabled={locked || row.absent || working}
                                    onChange={(e) =>
                                      updateSheetRow(row.student_profile_id, {
                                        parts: { ...row.parts, [part.componentId]: e.target.value },
                                        saved: false,
                                        error: undefined,
                                      })
                                    }
                                  />
                                </td>
                              ))}
                              <td data-label="Total">
                                {row.absent || partsEmpty(parts, row.parts)
                                  ? "—"
                                  : partsTotal(parts, row.parts)}
                                {row.error && (
                                  <div className="eds-field__error" role="alert">
                                    {row.error}
                                  </div>
                                )}
                              </td>
                            </>
                          ) : (
                            <td data-label="Marks">
                              <TextField
                                id={`sheet-marks-${row.student_profile_id}`}
                                label={`Marks for ${row.student_name}`}
                                type="number"
                                min="0"
                                step="0.01"
                                value={row.marks}
                                disabled={locked || row.absent || working}
                                error={row.error}
                                onChange={(e) =>
                                  updateSheetRow(row.student_profile_id, {
                                    marks: e.target.value,
                                    saved: false,
                                    error: undefined,
                                  })
                                }
                              />
                            </td>
                          )}
                          <td data-label="Absent">
                            <CheckboxField
                              id={`sheet-absent-${row.student_profile_id}`}
                              label={`Absent: ${row.student_name}`}
                              checked={row.absent}
                              disabled={locked || working}
                              onChange={(e) =>
                                updateSheetRow(row.student_profile_id, {
                                  absent: e.target.checked,
                                  marks: e.target.checked ? "" : row.marks,
                                  parts: e.target.checked ? {} : row.parts,
                                  saved: false,
                                  error: undefined,
                                })
                              }
                            />
                          </td>
                          <td data-label="Status">
                            {row.saved ? (
                              <StatusBadge status="ENTERED" />
                            ) : row.status ? (
                              <StatusBadge status={row.status} />
                            ) : (
                              <span className="app-hint">Not entered</span>
                            )}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
              <div className="app-inline-actions timetable-form-actions">
                <Button
                  type="button"
                  busy={sheetBusy}
                  disabled={working}
                  onClick={() => void saveSheet()}
                >
                  Save all marks
                </Button>
              </div>
            </>
          )}
        </Panel>
      )}
      {uploadsMarks && isSchool && uploadOnly && (
        <Notice tone="info">
          Outside marks can be uploaded only for a college. Choose a college.
        </Notice>
      )}
      {uploadsMarks && isCollege && tenantId && scheduleId && !marksClosed && approval && (
        <ExternalMarksUploadPanel
          key={scheduleId}
          tenantId={tenantId}
          scheduleId={scheduleId}
          sections={approval}
          onSaved={() => {
            loadApproval();
            loadSentBack();
          }}
        />
      )}
      {approvalReady && scheduleId && !marksClosed && (
        <Panel
          title={uploadOnly ? "Approval status" : "Send for approval"}
          description={
            uploadOnly
              ? "Where each section of this paper stands."
              : isSchool
                ? "When every student in a section has marks, send the paper. The section's class teacher reviews it, then the Principal approves it."
                : "When every student in a section has marks, send the paper. The Head of Department approves it, then the Principal, or the person who approves when there is no Principal."
          }
          action={
            !uploadOnly && approval && approval.length > 0 ? (
              <Button
                type="button"
                busy={submitting}
                disabled={
                  submitting ||
                  working ||
                  !canSubmitPaper ||
                  unsavedStudents.length > 0
                }
                onClick={() => void submitForApproval()}
              >
                Send for approval
              </Button>
            ) : undefined
          }
        >
          {approvalError && (
            <Notice tone="danger" onDismiss={() => setApprovalError("")}>
              {approvalError}
            </Notice>
          )}
          {canSubmitPaper && unsavedStudents.length > 0 && (
            <Notice tone="warning">
              Some marks are not saved yet: {unsavedNames}. Save them before you send the paper, so
              the approver sees the same marks as you.
            </Notice>
          )}
          {!approval && !approvalError && <p role="status">Loading the sections…</p>}
          {approval && approval.length === 0 && (
            <Notice tone="info">No students are enrolled in this paper's class yet.</Notice>
          )}
          {approval && approval.length > 0 && (
            <DataTable
              headers={["Section", "Marks", "Approval"]}
              ariaLabel="Approval of this paper by section"
              emptyMessage="No sections."
            >
              {approval.map((row) => (
                <tr key={row.sectionId}>
                  <td>{row.sectionLabel}</td>
                  <td>
                    {row.missingMarks > 0
                      ? `${row.missingMarks} of ${row.students} still need marks`
                      : `All ${row.students} entered`}
                    {row.withExaminer ? (
                      <span className="app-hint"> · {row.withExaminer} with the examiner</span>
                    ) : null}
                    {row.source === "EXTERNAL" ? (
                      <span className="app-hint"> · outside marks</span>
                    ) : null}
                  </td>
                  <td>
                    {row.status === "NOT_SUBMITTED" ? (
                      <span className="app-hint">Not sent yet</span>
                    ) : (
                      <StatusBadge status={row.status} />
                    )}
                    {row.status === "SUBMITTED" && row.waitingFor ? (
                      <span className="app-hint"> · waiting for {row.waitingFor}</span>
                    ) : null}
                    {row.status === "REJECTED" && row.reason ? (
                      <span className="app-hint"> · sent back: {row.reason}</span>
                    ) : null}
                  </td>
                </tr>
              ))}
            </DataTable>
          )}
        </Panel>
      )}
      {sentBack.length > 0 && (
        <Panel
          title="Sent back to you"
          description={
            uploadOnly
              ? "An approver sent these marks back. Correct the file, then upload it again."
              : "An approver sent these papers back. Correct the marks, then send the paper for approval again."
          }
        >
          <DataTable
            headers={["Paper", "Class", "Exam", "Reason", ""]}
            ariaLabel="Papers sent back to you"
            emptyMessage="Nothing was sent back to you."
          >
            {sentBack.map((row) => (
              <tr key={row.exam_paper_submission_id}>
                <td>{row.subject_name ?? "—"}</td>
                <td>{[row.class_name, row.section_name].filter(Boolean).join("-") || "—"}</td>
                <td>{row.cycle_name ?? "—"}</td>
                <td>
                  {row.reason ?? "—"}
                  {row.decided_by ? <span className="app-hint"> · {row.decided_by}</span> : null}
                </td>
                <td>
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={working}
                    onClick={() => openSentBack(row)}
                  >
                    {row.source === "EXTERNAL" ? "Upload again" : "Correct"}
                  </Button>
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
      {tenantId && <ExaminerMarksPanel tenantId={tenantId} onDecided={loadApproval} />}
      {dialog}
    </div>
  );
}
