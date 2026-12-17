import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { formatDay } from "../../../utils/dateUtils";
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
import { StudentPicker } from "../../students/components/StudentPicker";
import { useAcademicLookups } from "../hooks/useAcademicLookups";
import "./MarksEntrySheetPage.css";

type Mark = {
  exam_mark_id: string;
  student_profile_id: string;
  marks_obtained: number | null;
  is_absent: boolean;
  status: string;
};
type AwaitingMark = {
  exam_mark_id: string;
  status: string;
  marks_obtained: number | null;
  is_absent: boolean;
  student_name: string;
  student_code?: string | null;
  subject_name?: string | null;
  class_name?: string | null;
  cycle_name?: string | null;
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
type CycleRow = { exam_cycle_id: string; cycle_name: string };
type ScheduleRow = {
  exam_schedule_id: string;
  exam_date: string;
  course_offering_id: string;
  subject_name?: string | null;
  class_name?: string | null;
};

export default function MarksEntrySheetPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const { institutions } = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [cycles, setCycles] = useState<CycleRow[]>([]);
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
  const [awaiting, setAwaiting] = useState<AwaitingMark[]>([]);
  const [decidingId, setDecidingId] = useState("");
  // UX-28: class grid - fill the whole class at once.
  const [sheetRows, setSheetRows] = useState<SheetRow[]>([]);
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
    api
      .get<CycleRow[]>(`/api/tenants/${tenantId}/academic/exams/cycles`, {
        params: { institutionId },
      })
      .then((response) => {
        if (scope === scopeRef.current) setCycles(response.data);
      })
      .catch(() => {
        if (scope === scopeRef.current)
          setLookupNote("Exam cycles could not be loaded. Try choosing the institution again.");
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
        if (scope === scopeRef.current) setSchedules(response.data);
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

  // BLK-06: load the marks a Principal still has to decide for the chosen school. A caller who may not
  // approve gets an empty list (the server denies and we hide the panel), so this is safe to call always.
  const loadAwaiting = useCallback(() => {
    if (!tenantId || !institutionId) {
      setAwaiting([]);
      return;
    }
    api
      .get<AwaitingMark[]>(`/api/tenants/${tenantId}/academic/exams/marks/awaiting-approval`, {
        params: { institutionId },
      })
      .then((response) => setAwaiting(response.data))
      .catch(() => setAwaiting([]));
  }, [tenantId, institutionId]);

  useEffect(() => {
    loadAwaiting();
  }, [loadAwaiting]);

  const offeringLabel = new Map(offeringOptions.map((item) => [item.id, item.label]));
  const marksMissing = !absent && marks.trim() === "";
  const disabledReason = !institutionId
    ? "Choose an institution first."
    : !scheduleId
      ? "Choose the exam paper."
      : !studentId
        ? "Find and choose the student."
        : !isSchool && !externalExaminerId
          ? "Choose the external examiner."
          : marksMissing
            ? "Enter the marks, or tick Student absent."
            : "";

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
          ? "Marks saved. They now wait for the Principal to approve them."
          : "Marks saved. They now wait for the course teacher to approve them.",
      );
      loadAwaiting();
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
  }, [scheduleId]);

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
      if (value != null && (Number.isNaN(value) || value < 0 || (sheetMax != null && value > sheetMax))) {
        next[i] = { ...row, saved: false, error: sheetMax != null ? `Enter a number from 0 to ${sheetMax}.` : "Enter a valid number." };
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
      setSheetSaved(`${savedCount} student${savedCount === 1 ? "" : "s"} saved. They now wait for the Principal to approve them.`);
      loadAwaiting();
    } else {
      setSheetError("No marks were saved. Enter a mark or tick Absent for at least one student, then try again.");
    }
    setSheetBusy(false);
  }

  // BLK-06: the Principal (or exam in-charge) approves or rejects a school's entered marks in one step.
  async function principalDecide(id: string, choice: "APPROVED" | "REJECTED") {
    if (!tenantId) return;
    if (choice === "REJECTED") {
      const ok = await confirm({
        title: "Send these marks back for correction?",
        message: "The subject teacher will be able to correct and re-enter them.",
        confirmLabel: "Send back",
      });
      if (!ok) return;
    }
    setDecidingId(id);
    try {
      await api.post(`/api/tenants/${tenantId}/academic/exams/marks/${id}/principal-approve`, {
        decision: choice,
        comment: null,
      });
      toast.success(
        choice === "APPROVED"
          ? "Marks approved. Once every paper is approved the results can be published."
          : "Marks sent back to the subject teacher for correction.",
      );
      loadAwaiting();
    } catch (error) {
      toast.error(error, { title: "Could not record the decision" });
    } finally {
      setDecidingId("");
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Marks entry & approval"
        description={
          isSchool
            ? "Enter students’ marks for an exam. The Principal then approves them before results can be published."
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
          <div className="app-form-grid">
            <InstitutionPicker
              id="marks-institution"
              institutions={institutions}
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
                institutionId && cycles.length === 0
                  ? "No exam cycles yet. Create one under Exams."
                  : undefined
              }
            >
              <option value="">Choose an exam cycle</option>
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
                  : undefined
              }
            >
              <option value="">Choose a paper</option>
              {schedules.map((item) => (
                <option key={item.exam_schedule_id} value={item.exam_schedule_id}>
                  {[item.subject_name ?? offeringLabel.get(item.course_offering_id) ?? "Subject", item.class_name, formatDay(item.exam_date)].filter(Boolean).join(" · ")}
                </option>
              ))}
            </SelectField>
            {tenantId && institutionId && (
              <StudentPicker
                id="marks-student"
                tenantId={tenantId}
                institutionId={institutionId}
                value={studentId}
                onChange={(id) => setStudentId(id)}
                required
              />
            )}
            <TextField
              id="marks-obtained"
              label="Marks obtained"
              type="number"
              min="0"
              step="0.01"
              disabled={absent}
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
      {isSchool && scheduleId && (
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
      {awaiting.length > 0 && (
        <Panel
          title="Marks awaiting your approval"
          description="These marks were entered by subject teachers. Approve them, or send them back for correction. You cannot approve marks you entered yourself."
        >
          <DataTable
            headers={["Student", "Class", "Subject", "Exam", "Marks", ""]}
            ariaLabel="Marks awaiting approval"
            emptyMessage="No marks are waiting for your approval."
          >
            {awaiting.map((row) => (
              <tr key={row.exam_mark_id}>
                <td>
                  {row.student_name}
                  {row.student_code ? ` · ${row.student_code}` : ""}
                </td>
                <td>{row.class_name ?? "—"}</td>
                <td>{row.subject_name ?? "—"}</td>
                <td>{row.cycle_name ?? "—"}</td>
                <td>{row.is_absent ? "Absent" : (row.marks_obtained ?? "—")}</td>
                <td>
                  <div className="app-inline-actions">
                    <Button
                      type="button"
                      busy={decidingId === row.exam_mark_id}
                      disabled={decidingId !== ""}
                      onClick={() => void principalDecide(row.exam_mark_id, "APPROVED")}
                    >
                      Approve
                    </Button>
                    <Button
                      type="button"
                      variant="secondary"
                      disabled={decidingId !== ""}
                      onClick={() => void principalDecide(row.exam_mark_id, "REJECTED")}
                    >
                      Send back
                    </Button>
                  </div>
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
