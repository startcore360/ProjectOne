import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import {
  Form,
  Button,
  CheckboxField,
  DataTable,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  StatusBadge,
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useAcademicLookups } from "../hooks/useAcademicLookups";
import "./MarksEntrySheetPage.css";

type Mark = {
  exam_mark_id: string;
  student_profile_id: string;
  marks_obtained: number | null;
  is_absent: boolean;
  status: string;
};
// Retest 22 Dec (school results): a school paper goes for approval section by section (MARKS_SCHOOL):
// the section's Class Teacher reviews it, then the Principal approves it in Approvals.
type SectionApproval = {
  sectionId: string;
  sectionLabel: string;
  students: number;
  missingMarks: number;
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
};
type SheetRow = {
  student_profile_id: string;
  student_name: string;
  student_code?: string | null;
  marks: string;
  absent: boolean;
  status?: string | null;
  saved?: boolean;
  error?: string;
};
type CycleRow = { exam_cycle_id: string; cycle_name: string; status?: string; approval_required?: boolean };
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

export default function MarksEntrySheetPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const toast = useFeedback();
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
  const [externalExaminerId, setExternalExaminerId] = useState("");
  const [absent, setAbsent] = useState(false);
  const [markId, setMarkId] = useState("");
  const [moderatedMarks, setModeratedMarks] = useState("");
  const [decision, setDecision] = useState("APPROVED");
  const [comment, setComment] = useState("");
  const [formError, setFormError] = useState("");
  const [result, setResult] = useState<Mark | null>(null);
  const [busy, setBusy] = useState(false);
  const [approving, setApproving] = useState(false);
  const [moderating, setModerating] = useState(false);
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
  const { offeringOptions, teachers } = useAcademicLookups(tenantId, institutionId, [
    "offerings",
    "examiners",
  ]);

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
        if (wanted && response.data.some((item) => item.exam_schedule_id === wanted)) setScheduleId(wanted);
      })
      .catch(() => {
        if (scope === scopeRef.current)
          setLookupNote("The exam papers could not be loaded. Try choosing the cycle again.");
      });
  }, [tenantId, cycleId]);

  // BLK-06: a school approves marks in one tier (Principal), a college in two (course teacher + external
  // examiner). The institution's type decides which fields and workflow this screen shows.
  const selectedInstitution = institutions?.find((item) => item.institutionId === institutionId);
  const isSchool = selectedInstitution?.institutionType === "SCHOOL";


  // Where each section of the chosen school paper stands in the approval chain.
  const loadApproval = useCallback(() => {
    setApprovalError("");
    if (!tenantId || !scheduleId || !isSchool) {
      setApproval(null);
      return;
    }
    api
      .get<{ sections: SectionApproval[] }>(
        `/api/tenants/${tenantId}/academic/exams/schedules/${scheduleId}/approval-status`,
      )
      .then((response) => setApproval(response.data.sections ?? []))
      .catch((error) => {
        setApproval(null);
        setApprovalError(getApiErrorMessage(error));
      });
  }, [tenantId, scheduleId, isSchool]);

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

  function openSentBack(row: SentBackPaper) {
    setStudentId("");
    if (row.exam_cycle_id === cycleId) {
      setScheduleId(row.exam_schedule_id);
    } else {
      pendingScheduleRef.current = row.exam_schedule_id;
      setCycleId(row.exam_cycle_id);
    }
  }

  async function submitForApproval() {
    if (!tenantId || !scheduleId) return;
    const ok = await confirm({
      title: "Send this paper for approval?",
      message:
        "Each section goes to its class teacher to review, then to the Principal. You cannot change these marks while they wait. If they are sent back, you can correct them.",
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
  const marksMissing = !absent && marks.trim() === "";
  const marksError = absent || marksMissing ? "" : marksProblem(marks, sheetMax);
  const disabledReason = !institutionId
    ? "Choose an institution first."
    : !scheduleId
      ? "Choose the exam paper."
      : marksClosed
        ? `Marks open on ${formatDay(chosenPaper?.exam_date)}.`
      : !studentId
        ? "Find and choose the student."
        : !isSchool && !externalExaminerId
          ? "Choose the external examiner."
          : marksMissing
            ? "Enter the marks, or tick Student absent."
            : marksError;

  async function enter(event: FormEvent) {
    event.preventDefault();
    if (!tenantId || disabledReason) return;
    setBusy(true);
    setFormError("");
    try {
      const response = await api.post(`/api/tenants/${tenantId}/academic/exams/marks`, {
        examScheduleId: scheduleId,
        studentProfileId: studentId,
        marksObtained: absent ? null : Number(marks),
        isAbsent: absent,
        externalExaminerUserId: isSchool ? null : externalExaminerId,
      });
      setResult(response.data);
      setMarkId(response.data.exam_mark_id);
      toast.success(
        isSchool
          ? "Marks saved. When every student has marks, send the paper for approval."
          : "Marks saved. They now wait for the course teacher to approve them.",
      );
      loadApproval();
    } catch (error) {
      setFormError(toast.formError(error, "The marks could not be saved."));
    } finally {
      setBusy(false);
    }
  }

  async function approveFirstTier() {
    if (!tenantId || !markId) return;
    const ok = await confirm({
      title: "Approve these marks as the course teacher?",
      message: "The marks then move to the external examiner for moderation.",
      confirmLabel: "Approve marks",
      confirmTone: "primary",
    });
    if (!ok) return;
    setApproving(true);
    try {
      const response = await api.post(
        `/api/tenants/${tenantId}/academic/exams/marks/${markId}/course-teacher-approve`,
      );
      setResult(response.data);
      toast.success("Course teacher approval recorded. External moderation is next.");
    } catch (error) {
      toast.error(error, { title: "Could not record the approval" });
    } finally {
      setApproving(false);
    }
  }

  async function moderate(event: FormEvent) {
    event.preventDefault();
    if (!tenantId || !markId) return;
    if (decision === "REJECTED") {
      const ok = await confirm({
        title: "Reject these marks?",
        message: "The marks go back for correction and are not final.",
        confirmLabel: "Reject marks",
      });
      if (!ok) return;
    }
    setModerating(true);
    setFormError("");
    try {
      const response = await api.post(
        `/api/tenants/${tenantId}/academic/exams/marks/${markId}/external-moderation`,
        {
          moderatedMarks: absent ? null : Number(moderatedMarks),
          decision,
          comment,
        },
      );
      setResult(response.data);
      toast.success(
        decision === "APPROVED"
          ? "External moderation approved the marks."
          : "External moderation rejected the marks.",
      );
    } catch (error) {
      setFormError(toast.formError(error, "External moderation could not be saved."));
    } finally {
      setModerating(false);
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
    setStudentId("");
    setMarks("");
    setAbsent(false);
    setMarkId("");
    setModeratedMarks("");
    setResult(null);
    setFormError("");
  }, [scheduleId]);

  useEffect(() => {
    if (!tenantId || !scheduleId) return;
    let current = true;
    api
      .get(`/api/tenants/${tenantId}/academic/exams/schedules/${scheduleId}/marks-sheet`)
      .then((response) => {
        if (!current) return;
        setPaperStudentsError("");
        setSheetMax(response.data.maxMarks != null ? Number(response.data.maxMarks) : null);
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
  }, [tenantId, scheduleId]);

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
      setSheetRows(
        (response.data.students ?? []).map((s: Record<string, unknown>) => ({
          student_profile_id: String(s.student_profile_id),
          student_name: String(s.student_name ?? ""),
          student_code: (s.student_code as string | null) ?? null,
          marks: s.marks_obtained != null ? String(s.marks_obtained) : "",
          absent: Boolean(s.is_absent),
          status: (s.status as string | null) ?? null,
        })),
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
      if (!row.absent && row.marks.trim() === "") {
        next[i] = { ...row, error: undefined };
        continue;
      }
      const value = row.absent ? null : Number(row.marks);
      const problem = row.absent ? "" : marksProblem(row.marks, sheetMax);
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
        });
        next[i] = { ...row, status: "ENTERED", saved: true, error: undefined };
        savedCount += 1;
      } catch (error) {
        next[i] = { ...row, saved: false, error: toast.formError(error, "This student's marks could not be saved.") };
      }
    }
    setSheetRows(next);
    if (savedCount > 0) {
      setSheetSaved(`${savedCount} student${savedCount === 1 ? "" : "s"} saved. When every student has marks, send the paper for approval.`);
      loadApproval();
    } else {
      setSheetError("No marks were saved. Enter a mark or tick Absent for at least one student, then try again.");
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
            : "Enter students’ marks for an exam. The marks are then checked and approved by the course teacher and an external examiner before they are final."
        }
      />
      <Panel
        title="Enter marks"
        description="Choose the exam paper and the student, then save the marks."
      >
        <Form onSubmit={enter} className="app-form" noValidate>
          {formError && !markId && (
            <Notice tone="danger" onDismiss={() => setFormError("")}>
              {formError}
            </Notice>
          )}
          {lookupNote && <Notice tone="warning">{lookupNote}</Notice>}
          {marksClosed && (
            <Notice tone="warning">
              This exam is on {formatDay(chosenPaper?.exam_date)}. Marks can be entered from that day.
            </Notice>
          )}
          <div className="app-form-grid">
            <InstitutionPicker
              id="marks-institution"
              institutions={institutions}
              loading={institutionsLoading}
              value={institutionId}
              onChange={(next) => {
                setInstitutionId(next);
                setStudentId("");
                setExternalExaminerId("");
              }}
            />
            <SelectField
              id="marks-cycle"
              label="Exam cycle"
              required
              value={cycleId}
              disabled={!institutionId || cycles.length === 0}
              onChange={(e) => setCycleId(e.target.value)}
              hint={
                institutionId && !cyclesLoading && cycles.length === 0
                  ? "No approved exam cycles yet. Create one under Exams and have its timetable approved."
                  : undefined
              }
            >
              <option value="">{cyclesLoading ? "Loading exam cycles…" : "Choose an exam cycle"}</option>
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
              disabled={!cycleId || schedules.length === 0}
              onChange={(e) => setScheduleId(e.target.value)}
              hint={
                cycleId && schedules.length === 0
                  ? "No papers are scheduled in this cycle."
                  : schedules.length > 0 && schedules.every((item) => item.can_enter_marks === false)
                    ? "You are not allocated to teach any paper in this cycle. Ask the School Admin to allocate your subjects."
                    : undefined
              }
            >
              <option value="">Choose a paper</option>
              {schedules.map((item) => {
                // RT-02d: a paper the teacher does not teach stays visible but cannot be picked.
                const notYours = item.can_enter_marks === false;
                return (
                  <option key={item.exam_schedule_id} value={item.exam_schedule_id} disabled={notYours && item.exam_schedule_id !== scheduleId}>
                    {[item.subject_name ?? offeringLabel.get(item.course_offering_id) ?? "Subject", item.class_name, formatDay(item.exam_date)].filter(Boolean).join(" · ")}
                    {notYours ? " (not your subject)" : ""}
                  </option>
                );
              })}
            </SelectField>
            <SelectField
              id="marks-student"
              label="Student"
              value={studentId}
              onChange={(event) => setStudentId(event.target.value)}
              required
              disabled={!paperStudents || Boolean(paperStudentsError)}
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
            <TextField
              id="marks-obtained"
              label="Marks obtained"
              type="number"
              min="0"
              step="0.01"
              disabled={absent || marksClosed}
              error={marksError || undefined}
              value={marks}
              onChange={(e) => setMarks(e.target.value)}
            />
            {!isSchool && (
              <SelectField
                id="marks-examiner"
                label="External examiner"
                required
                value={externalExaminerId}
                disabled={!institutionId || teachers.length === 0}
                onChange={(e) => setExternalExaminerId(e.target.value)}
                hint={
                  institutionId && teachers.length === 0
                    ? "No examiners could be listed for your role."
                    : undefined
                }
              >
                <option value="">Choose an examiner</option>
                {teachers.map((teacher) => (
                  <option key={teacher.staffProfileId} value={teacher.userAccountId ?? ""}>
                    {teacher.fullName}
                    {teacher.designation ? ` · ${teacher.designation}` : ""}
                  </option>
                ))}
              </SelectField>
            )}
            <CheckboxField
              id="marks-absent"
              label="Student absent"
              checked={absent}
              disabled={marksClosed}
              onChange={(e) => setAbsent(e.target.checked)}
            />
          </div>
          <div className="app-inline-actions timetable-form-actions">
            {disabledReason && (
              <span className="app-hint" role="status">
                {disabledReason}
              </span>
            )}
            <Button type="submit" busy={busy} disabled={busy || Boolean(disabledReason)}>
              Save marks
            </Button>
          </div>
        </Form>
      </Panel>
      {isSchool && scheduleId && !marksClosed && (
        <Panel
          title="Fill the whole class"
          description="Load every student in this paper's class and enter all their marks on one screen."
          action={
            <Button
              type="button"
              variant="secondary"
              busy={sheetBusy && !sheetLoaded}
              disabled={sheetBusy}
              onClick={() => void loadSheet()}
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
          {sheetSaved && <Notice tone="success" onDismiss={() => setSheetSaved("")}>{sheetSaved}</Notice>}
          {sheetLoaded && sheetRows.length === 0 && !sheetBusy && (
            <Notice tone="info">No students are enrolled in this paper's class yet.</Notice>
          )}
          {sheetRows.length > 0 && (
            <>
              <p className="app-hint">
                {sheetMax != null ? `Maximum marks: ${sheetMax}.` : ""} Enter a mark or tick Absent for each
                student. Students whose marks are already approved or under moderation cannot be changed here.
              </p>
              <table className="app-table marks-sheet-grid">
                <thead>
                  <tr>
                    <th scope="col">Student</th>
                    <th scope="col">Marks</th>
                    <th scope="col">Absent</th>
                    <th scope="col">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {sheetRows.map((row) => {
                    const locked = sheetRowLocked(row.status);
                    return (
                      <tr key={row.student_profile_id}>
                        <td>
                          {row.student_name}
                          {row.student_code ? <span className="app-hint"> · {row.student_code}</span> : null}
                        </td>
                        <td>
                          <TextField
                            id={`sheet-marks-${row.student_profile_id}`}
                            label={`Marks for ${row.student_name}`}
                            type="number"
                            min="0"
                            step="0.01"
                            value={row.marks}
                            disabled={locked || row.absent || sheetBusy}
                            error={row.error}
                            onChange={(e) => updateSheetRow(row.student_profile_id, { marks: e.target.value, saved: false, error: undefined })}
                          />
                        </td>
                        <td>
                          <CheckboxField
                            id={`sheet-absent-${row.student_profile_id}`}
                            label={`Absent: ${row.student_name}`}
                            checked={row.absent}
                            disabled={locked || sheetBusy}
                            onChange={(e) => updateSheetRow(row.student_profile_id, { absent: e.target.checked, marks: e.target.checked ? "" : row.marks, saved: false, error: undefined })}
                          />
                        </td>
                        <td>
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
              <div className="app-inline-actions timetable-form-actions">
                <Button type="button" busy={sheetBusy} disabled={sheetBusy} onClick={() => void saveSheet()}>
                  Save all marks
                </Button>
              </div>
            </>
          )}
        </Panel>
      )}
      {!isSchool && markId && (
        <Panel
          title="Moderation workflow"
          description="Two checks before marks are final: the course teacher, then the external examiner."
          action={
            result ? (
              <span>
                Current status: <StatusBadge status={result.status} />
              </span>
            ) : undefined
          }
        >
          <div className="app-inline-actions">
            <Button
              type="button"
              variant="secondary"
              busy={approving}
              disabled={approving}
              onClick={() => void approveFirstTier()}
            >
              Course teacher: approve first tier
            </Button>
          </div>
          <Form onSubmit={moderate} className="app-form" noValidate>
            {formError && (
              <Notice tone="danger" onDismiss={() => setFormError("")}>
                {formError}
              </Notice>
            )}
            <div className="app-form-grid">
              <TextField
                id="marks-moderated"
                label="Moderated marks"
                type="number"
                min="0"
                step="0.01"
                disabled={absent}
                value={moderatedMarks}
                onChange={(e) => setModeratedMarks(e.target.value)}
              />
              <SelectField
                id="marks-decision"
                label="External decision"
                value={decision}
                onChange={(e) => setDecision(e.target.value)}
              >
                <option value="APPROVED">Approve</option>
                <option value="REJECTED">Reject</option>
              </SelectField>
              <TextAreaField
                id="marks-comment"
                label="Examiner comment"
                value={comment}
                onChange={(e) => setComment(e.target.value)}
              />
            </div>
            <div className="app-inline-actions timetable-form-actions">
              <Button type="submit" busy={moderating} disabled={moderating}>
                Submit external moderation
              </Button>
            </div>
          </Form>
        </Panel>
      )}
      {isSchool && scheduleId && !marksClosed && (
        <Panel
          title="Send for approval"
          description="When every student in a section has marks, send the paper. The section's class teacher reviews it, then the Principal approves it."
          action={
            approval && approval.length > 0 ? (
              <Button
                type="button"
                busy={submitting}
                disabled={submitting || !canSubmitPaper}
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
          description="An approver sent these papers back. Correct the marks, then send the paper for approval again."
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
                  <Button type="button" variant="secondary" onClick={() => openSentBack(row)}>
                    Correct
                  </Button>
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
      {dialog}
    </div>
  );
}
