import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { formatDay } from "../../../utils/dateUtils";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import {
  Form,
  Button,
  CheckboxField,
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

type Mark = {
  exam_mark_id: string;
  student_profile_id: string;
  marks_obtained: number | null;
  is_absent: boolean;
  status: string;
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

  const offeringLabel = new Map(offeringOptions.map((item) => [item.id, item.label]));
  const marksMissing = !absent && marks.trim() === "";
  const disabledReason = !institutionId
    ? "Choose an institution first."
    : !scheduleId
      ? "Choose the exam paper."
      : !studentId
        ? "Find and choose the student."
        : !externalExaminerId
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
        externalExaminerUserId: externalExaminerId,
      });
      setResult(response.data);
      setMarkId(response.data.exam_mark_id);
      toast.success("Marks saved. They now wait for the course teacher to approve them.");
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

  return (
    <div className="app-page">
      <PageHeader
        title="Marks entry & moderation"
        description="Enter students’ marks for an exam. The marks are then checked and approved by the course teacher and an external examiner before they are final."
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
      {markId && (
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
      {dialog}
    </div>
  );
}
