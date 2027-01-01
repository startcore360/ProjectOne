import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import { Link } from "react-router-dom";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import {
  Form,
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  Modal,
  SelectField,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useFeedback, useFormErrors, useInstitutions } from "../../../hooks";
import { formatDay } from "../../../utils/dateUtils";
import {
  institutionService,
  type AcademicSessionItem,
  type CourseOfferingItem,
  type SchoolClassItem,
  type SubjectItem,
} from "../../institution-admin/api/institutionService";
import { staffService, type TeacherLookupItem } from "../../institution-admin/api/staffService";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { examSetupApi, patternMarks, type ExamPattern } from "../api/examSetupApi";
import { ExamPatternSelect } from "../components/ExamPatternSelect";
import { UniversityExamsPanel } from "../components/UniversityExamsPanel";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { ExamCycleEditModal, ExamPaperEditModal } from "../components/ExamEditModals";
import { checkPaper } from "../examPaperRules";
import type { ExamCycleRow, ExamPaperRow, ExamRoom } from "../examTypes";

type SemesterChoice = { semesterId: string; label: string };

const CYCLE_TYPES = [
  { value: "INTERNAL", label: "Internal" },
  { value: "MID_TERM", label: "Mid-term" },
  { value: "FINAL_SEMESTER", label: "Final semester" },
];

const PAPER_HEADERS = ["Date", "Time", "Subject", "Max", "Pass", "Room", "Invigilators"];

function marksStatus(paper: ExamPaperRow): string {
  const entered = paper.marks_entered ?? 0;
  const approved = paper.marks_approved ?? 0;
  if (entered === 0) return "Not entered";
  if (approved === entered)
    return `Approved for ${entered === 1 ? "1 student" : `${entered} students`}`;
  return `${entered} entered, ${approved} approved`;
}

/**
 * Show an exam date in the app's one date style ("18 Dec 2026"). This used to call
 * toLocaleDateString() with no locale, so on a US-locale browser the Exams page showed MM/DD/YYYY
 * while the rest of the app shows DD-MM style — the shared formatDay keeps every screen consistent.
 * formatDay returns "—" for an empty value; the table previously showed a blank cell, so keep that.
 */
function formatExamDate(value: string | null | undefined): string {
  if (!value) return "";
  return formatDay(value);
}

/**
 * Exam scheduling in two steps: create the exam cycle, then schedule each paper in it. Everything that used
 * to be a typed ID (institution, session, semester, course, room, invigilator) is now chosen by name.
 *
 * Without EXAM_SCHEDULE_INTERNAL the page is read-only: the timetable and the state of the marks. The Controller of
 * Examinations (EXAM_SCHEDULE_UNIVERSITY) also plans university exams here, and only the Controller changes them.
 */
export default function ExamSchedulePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);

  const { can, permissions } = useTenantAccess();
  const canPrepare = can("EXAM_SCHEDULE_INTERNAL");
  const canPlanUniversity = can("EXAM_SCHEDULE_UNIVERSITY");

  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const cycleErrors = useFormErrors();
  const paperErrors = useFormErrors();
  const { institutions, loading: institutionsLoading } = useInstitutions(tenantId);
  // lookups
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [semesters, setSemesters] = useState<SemesterChoice[]>([]);
  const [offerings, setOfferings] = useState<CourseOfferingItem[]>([]);
  const [subjects, setSubjects] = useState<SubjectItem[]>([]);
  const [schoolClasses, setSchoolClasses] = useState<SchoolClassItem[]>([]);
  const [rooms, setRooms] = useState<ExamRoom[]>([]);
  const [teachers, setTeachers] = useState<TeacherLookupItem[]>([]);

  // step 1: exam cycle
  // A school's role already names its institution. Starting from it means the sessions and cycles load
  // on first visit, not only after a reload.
  const activeInstitutionId = useActiveInstitutionId();
  const [institutionId, setInstitutionId] = useState("");
  const [academicSessionId, setAcademicSessionId] = useState("");
  const [semesterId, setSemesterId] = useState("");
  const [cycleName, setCycleName] = useState("");
  const [cycleType, setCycleType] = useState("INTERNAL");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [cycleId, setCycleId] = useState("");
  const [cycles, setCycles] = useState<ExamCycleRow[]>([]);

  // step 2: a paper in the cycle
  const [courseOfferingId, setCourseOfferingId] = useState("");
  const [examDate, setExamDate] = useState("");
  const [startTime, setStartTime] = useState("");
  const [endTime, setEndTime] = useState("");
  const [maxMarks, setMaxMarks] = useState("100");
  const [passMarks, setPassMarks] = useState("40");
  const [roomId, setRoomId] = useState("");
  const [patternId, setPatternId] = useState("");
  const [patterns, setPatterns] = useState<ExamPattern[]>([]);
  const [schedules, setSchedules] = useState<ExamPaperRow[]>([]);

  // EX-07: "none yet" is only said once the answer has arrived.
  const [lookupsLoading, setLookupsLoading] = useState(false);
  const [cyclesLoading, setCyclesLoading] = useState(false);
  const [papersLoading, setPapersLoading] = useState(false);
  const [papersError, setPapersError] = useState("");
  const [sessionsFailed, setSessionsFailed] = useState(false);
  const [editingCycle, setEditingCycle] = useState<ExamCycleRow | null>(null);
  const [editingPaper, setEditingPaper] = useState<ExamPaperRow | null>(null);
  const [invigilatorPaperId, setInvigilatorPaperId] = useState("");
  const [staffUserId, setStaffUserId] = useState("");
  const [invigilatorError, setInvigilatorError] = useState("");

  const [feedback, setFeedback] = useState<{ tone: "info" | "danger"; message: string } | null>(
    null,
  );
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!institutionId && activeInstitutionId) setInstitutionId(activeInstitutionId);
  }, [activeInstitutionId, institutionId]);

  // everything that depends on the chosen institution
  useEffect(() => {
    // These lists only serve the forms, and a reader may be refused them.
    if (!tenantId || !institutionId || !canPrepare) {
      setSessions([]);
      setSemesters([]);
      setOfferings([]);
      setSubjects([]);
      setSchoolClasses([]);
      setRooms([]);
      setTeachers([]);
      return undefined;
    }
    let active = true;
    setLookupsLoading(true);
    void Promise.allSettled([
      institutionService.listAcademicSessions(tenantId, institutionId),
      institutionService.listCourseOfferings(tenantId, institutionId),
      institutionService.listSubjects(tenantId, institutionId),
      api
        .get<ExamRoom[]>(`/api/tenants/${tenantId}/timetable/rooms`, { params: { institutionId } })
        .then((res) => res.data),
      staffService.teacherLookup(tenantId, institutionId, "SUBJECT_ALLOCATE"),
      loadSemesters(tenantId, institutionId),
      institutionService.listSchoolClasses(tenantId, institutionId),
    ]).then(
      ([
        sessionRows,
        offeringRows,
        subjectRows,
        roomRows,
        teacherRows,
        semesterRows,
        classRows,
      ]) => {
        if (!active) return;
        setSessions(sessionRows.status === "fulfilled" ? sessionRows.value : []);
        setSessionsFailed(sessionRows.status === "rejected");
        setOfferings(offeringRows.status === "fulfilled" ? offeringRows.value : []);
        setSubjects(subjectRows.status === "fulfilled" ? subjectRows.value : []);
        setSchoolClasses(classRows.status === "fulfilled" ? classRows.value : []);
        setRooms(roomRows.status === "fulfilled" ? roomRows.value : []);
        setTeachers(teacherRows.status === "fulfilled" ? teacherRows.value : []);
        setSemesters(semesterRows.status === "fulfilled" ? semesterRows.value : []);
        setLookupsLoading(false);
      },
    );
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, canPrepare]);

  // Patterns are optional: when they cannot be loaded, a paper is added with one mark as before.
  useEffect(() => {
    setPatterns([]);
    setPatternId("");
    if (!tenantId || !institutionId || (!canPrepare && !canPlanUniversity)) return undefined;
    let active = true;
    examSetupApi
      .listPatterns(tenantId, institutionId)
      .then((answer) => {
        if (active) setPatterns(answer.items ?? []);
      })
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, canPrepare, canPlanUniversity]);

  const subjectNameByOffering = useMemo(() => {
    const names = new Map(subjects.map((item) => [item.subjectId, item.subjectName]));
    return new Map(
      offerings.map((item) => [item.courseOfferingId, names.get(item.subjectId) ?? "Subject"]),
    );
  }, [offerings, subjects]);
  // The same subject is taught in many classes. The dropdown adds the class: "Mathematics - Grade 1".
  const offeringLabelById = useMemo(() => {
    const classNames = new Map(schoolClasses.map((item) => [item.classId, item.className]));
    return new Map(
      offerings.map((item) => {
        const subject = subjectNameByOffering.get(item.courseOfferingId) ?? "Subject";
        const className = item.classId ? classNames.get(item.classId) : undefined;
        return [item.courseOfferingId, className ? `${subject} - ${className}` : subject] as const;
      }),
    );
  }, [offerings, schoolClasses, subjectNameByOffering]);
  const roomNameById = useMemo(
    () => new Map(rooms.map((room) => [room.room_id, room.room_number])),
    [rooms],
  );
  const paperLabel = (paper: ExamPaperRow) =>
    offeringLabelById.get(paper.course_offering_id) ??
    [paper.subject_name ?? "Subject", paper.class_name].filter(Boolean).join(" - ");
  const openCycleRow = cycles.find((item) => item.exam_cycle_id === cycleId);
  const cycleSessionId = openCycleRow?.academic_session_id ?? academicSessionId;
  // EX-09: class order first ("Class 2" before "Class 10"), then subject.
  const offeringsInSession = useMemo(() => {
    const classNames = new Map(schoolClasses.map((item) => [item.classId, item.className]));
    const order = (item: CourseOfferingItem) =>
      (item.classId ? classNames.get(item.classId) : undefined) ?? "";
    return offerings
      .filter((item) => !cycleSessionId || item.academicSessionId === cycleSessionId)
      .sort(
        (a, b) =>
          order(a).localeCompare(order(b), "en", { numeric: true }) ||
          (subjectNameByOffering.get(a.courseOfferingId) ?? "").localeCompare(
            subjectNameByOffering.get(b.courseOfferingId) ?? "",
          ),
      );
  }, [offerings, schoolClasses, subjectNameByOffering, cycleSessionId]);
  const scheduledOfferings = new Set(schedules.map((item) => item.course_offering_id));

  const isSchool =
    institutions.find((item) => item.institutionId === institutionId)?.institutionType === "SCHOOL";
  const cycleTypes = CYCLE_TYPES.map((item) => ({
    value: item.value,
    label:
      item.value === "FINAL_SEMESTER" && (canPrepare ? semesters.length === 0 : isSchool)
        ? "Final exam"
        : item.label,
  }));
  // UD-58: the Admin publishes. The Examination Clerk prepares the timetable only.
  const publisherName = isSchool ? "School Admin" : "College Admin";
  const canPublish = permissions?.activeRoleCode === (isSchool ? "SCHOOL_ADMIN" : "COLLEGE_ADMIN");
  const isUniversityExam = (item?: ExamCycleRow) => item?.schedule_owner === "CONTROLLER";
  const canChange = (item?: ExamCycleRow) =>
    isUniversityExam(item) ? canPlanUniversity : canPrepare;
  const chosenSession = sessions.find((item) => item.academicSessionId === academicSessionId);
  const editSession = sessions.find(
    (item) => item.academicSessionId === editingCycle?.academic_session_id,
  );
  const cycleIsDraft = openCycleRow?.status === "DRAFT";
  const approvedCycle =
    openCycleRow?.status === "SCHEDULED" && Boolean(openCycleRow.approval_required);
  const canAddPaper = canPrepare && !isUniversityExam(openCycleRow) && cycleIsDraft;
  const canEditPapers = cycleIsDraft && canChange(openCycleRow);
  const paperHeaders = [
    ...PAPER_HEADERS,
    ...(canPrepare ? [] : ["Marks"]),
    ...(canPrepare || canEditPapers ? ["Actions"] : []),
  ];
  const invigilatorPaper = schedules.find((item) => item.exam_schedule_id === invigilatorPaperId);

  async function createCycle(event: FormEvent) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true);
    setFeedback(null);
    cycleErrors.clearAll();
    try {
      const response = await api.post(`/api/tenants/${tenantId}/academic/exams/cycles`, {
        institutionId,
        academicSessionId,
        semesterId: semesterId || null,
        name: cycleName.trim(),
        cycleType,
        startDate,
        endDate,
      });
      // EX-02: an emptied form cannot create the same cycle twice.
      setCycleName("");
      setStartDate("");
      setEndDate("");
      setSchedules([]);
      setCycleId(response.data.exam_cycle_id);
      await loadCycles();
      toast.success("Exam cycle created. Now add the papers below.");
    } catch (error) {
      cycleErrors.handleApiError(error);
    } finally {
      setBusy(false);
    }
  }

  const loadCycles = useCallback(
    async (forInstitutionId = institutionId) => {
      if (!tenantId || !forInstitutionId) {
        setCycles([]);
        return;
      }
      setCyclesLoading(true);
      try {
        const response = await api.get<ExamCycleRow[]>(
          `/api/tenants/${tenantId}/academic/exams/cycles`,
          { params: { institutionId: forInstitutionId } },
        );
        setCycles(response.data);
      } catch (error) {
        setCycles([]);
        setFeedback({ tone: "danger", message: getApiErrorMessage(error) });
      } finally {
        setCyclesLoading(false);
      }
    },
    [tenantId, institutionId],
  );

  useEffect(() => {
    void loadCycles();
  }, [loadCycles]);

  async function sendForApproval(id: string) {
    if (!tenantId) return;
    const ok = await confirm({
      title: "Send this exam timetable for approval?",
      message: "It is locked while it waits. To change it after that, cancel the request or ask the approver to send it back.",
      confirmLabel: "Send for approval",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setFeedback(null);
    try {
      const response = await api.post<{ message?: string }>(
        `/api/tenants/${tenantId}/academic/exams/cycles/${id}/submit-for-approval`,
      );
      setFeedback({
        tone: "info",
        message: response.data?.message ?? "The exam timetable was sent for approval.",
      });
      void loadCycles();
    } catch (error) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(error) });
    } finally {
      setBusy(false);
    }
  }

  async function publishCycle(item: ExamCycleRow) {
    if (!tenantId) return;
    const ok = await confirm({
      title: `Publish "${item.cycle_name}"?`,
      message:
        "Students and parents will see the exam dates. After publishing, the timetable cannot be changed or deleted.",
      confirmLabel: "Publish exam",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setFeedback(null);
    try {
      await api.post(
        `/api/tenants/${tenantId}/academic/exams/cycles/${item.exam_cycle_id}/publish`,
      );
      toast.success(`"${item.cycle_name}" was published.`);
    } catch (error) {
      toast.error(error, { title: "Could not publish the exam timetable" });
    }
    await loadCycles();
    setBusy(false);
  }

  async function openCycle(id: string) {
    setCycleId(id);
    setSchedules([]);
    setFeedback(null);
    paperErrors.clearAll();
    setCourseOfferingId("");
    await loadSchedules(id);
  }

  async function loadSchedules(forCycleId = cycleId) {
    if (!tenantId || !forCycleId) return;
    setPapersLoading(true);
    setPapersError("");
    try {
      const response = await api.get<ExamPaperRow[]>(
        `/api/tenants/${tenantId}/academic/exams/cycles/${forCycleId}/schedules`,
      );
      setSchedules(response.data);
    } catch (error) {
      setPapersError(getApiErrorMessage(error));
    } finally {
      setPapersLoading(false);
    }
  }

  async function addSchedule(event: FormEvent) {
    event.preventDefault();
    if (!tenantId) return;
    paperErrors.clearAll();
    setFeedback(null);
    const problem = checkPaper({ startTime, endTime, maxMarks, passMarks });
    if (problem) {
      paperErrors.setFieldError(problem.field, problem.message);
      return;
    }
    setBusy(true);
    try {
      await api.post(`/api/tenants/${tenantId}/academic/exams/schedules`, {
        examCycleId: cycleId,
        courseOfferingId,
        examDate,
        startTime,
        endTime,
        maxMarks: Number(maxMarks),
        passMarks: Number(passMarks),
        roomId: roomId || null,
        examPatternId: patternId || null,
      });
      // The time and marks usually repeat for the next paper, so only the subject and day are emptied.
      setCourseOfferingId("");
      setExamDate("");
      toast.success("Paper added. Choose its invigilator in the timetable below.");
      await Promise.all([loadSchedules(), loadCycles()]);
    } catch (error) {
      paperErrors.handleApiError(error);
    } finally {
      setBusy(false);
    }
  }

  async function deleteCycle(item: ExamCycleRow) {
    if (!tenantId) return;
    const papers = item.paper_count ?? 0;
    const ok = await confirm({
      title: `Delete "${item.cycle_name}"?`,
      message:
        papers > 0
          ? `Its ${papers === 1 ? "1 paper is" : `${papers} papers are`} deleted too. This cannot be undone.`
          : "This cannot be undone.",
      confirmLabel: "Delete cycle",
    });
    if (!ok) return;
    try {
      await api.delete(`/api/tenants/${tenantId}/academic/exams/cycles/${item.exam_cycle_id}`, {
        params: { rowVersion: item.row_version },
      });
      if (item.exam_cycle_id === cycleId) {
        setCycleId("");
        setSchedules([]);
      }
      toast.success("Exam cycle deleted.");
      await loadCycles();
    } catch (error) {
      toast.error(error, { title: "Could not delete the exam cycle" });
    }
  }

  async function deletePaper(item: ExamPaperRow) {
    if (!tenantId) return;
    const ok = await confirm({
      title: `Delete the ${paperLabel(item)} paper?`,
      message: "It is removed from this exam timetable. This cannot be undone.",
      confirmLabel: "Delete paper",
    });
    if (!ok) return;
    try {
      await api.delete(
        `/api/tenants/${tenantId}/academic/exams/schedules/${item.exam_schedule_id}`,
        { params: { rowVersion: item.row_version } },
      );
      toast.success("Paper deleted.");
      await Promise.all([loadSchedules(), loadCycles()]);
    } catch (error) {
      toast.error(error, { title: "Could not delete the paper" });
    }
  }

  async function changeInvigilator(action: "add" | "remove", staffId: string) {
    if (!tenantId || !invigilatorPaperId || !staffId) return;
    setBusy(true);
    setInvigilatorError("");
    const url = `/api/tenants/${tenantId}/academic/exams/schedules/${invigilatorPaperId}/invigilators/${staffId}`;
    try {
      if (action === "add") await api.post(url);
      else await api.delete(url);
      setStaffUserId("");
      toast.success(action === "add" ? "Invigilator assigned." : "Invigilator removed.");
      await loadSchedules();
    } catch (error) {
      setInvigilatorError(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Exams"
        description={
          canPrepare
            ? "Plan your exams step by step. First create an exam cycle, such as internal, mid-term or final. Then add each paper with its subject, date and time, and choose an invigilator."
            : canPlanUniversity
              ? "Plan university exams for many colleges, and see the exam timetable of every college."
              : "See the exam timetable, and whether the marks are entered and approved."
        }
      />

      {feedback && (
        <Notice tone={feedback.tone} onDismiss={() => setFeedback(null)}>
          {feedback.message}
        </Notice>
      )}

      {tenantId && canPlanUniversity && (
        <UniversityExamsPanel
          tenantId={tenantId}
          onChanged={() => {
            setCycleId("");
            setSchedules([]);
            void loadCycles();
          }}
        />
      )}

      {!canPrepare && (
        <InstitutionPicker
          id="exam-institution"
          institutions={institutions}
          value={institutionId}
          loading={institutionsLoading}
          required={false}
          onChange={(next) => {
            setInstitutionId(next);
            setCycleId("");
            setSchedules([]);
          }}
        />
      )}

      {(cycles.length > 0 || (cyclesLoading && Boolean(institutionId))) && (
        <Panel
          title={canPrepare ? "Your exam cycles" : "Exam cycles"}
          description={
            canPrepare
              ? "Open a cycle to add papers or see its timetable. A cycle can be changed or deleted while it is a draft."
              : "Open a cycle to see its timetable."
          }
        >
          <DataTable
            headers={["Cycle", "Type", "Dates", "Papers", "Status", "Actions"]}
            loading={cyclesLoading && cycles.length === 0}
            loadingLabel="Loading exam cycles"
            ariaLabel={canPrepare ? "Your exam cycles" : "Exam cycles"}
          >
            {cycles.map((item) => (
              <tr key={item.exam_cycle_id}>
                <td>
                  <strong>{item.cycle_name}</strong>
                </td>
                <td>
                  {isUniversityExam(item)
                    ? "University"
                    : (cycleTypes.find((type) => type.value === item.cycle_type)?.label ??
                      item.cycle_type)}
                </td>
                <td>
                  {formatExamDate(item.start_date)} to {formatExamDate(item.end_date)}
                </td>
                <td>{item.paper_count ?? "—"}</td>
                <td>
                  <StatusBadge status={item.status} />
                  {item.status === "DRAFT" && item.sent_back_at && (
                    <p className="app-hint">
                      Sent back{item.sent_back_by ? ` by ${item.sent_back_by}` : ""} on{" "}
                      {formatDay(item.sent_back_at)}
                      {item.sent_back_reason ? `: ${item.sent_back_reason}` : "."}
                    </p>
                  )}
                </td>
                <td>
                  <div className="app-inline-actions">
                    <Button
                      size="sm"
                      variant={item.exam_cycle_id === cycleId ? "primary" : "secondary"}
                      onClick={() => void openCycle(item.exam_cycle_id)}
                    >
                      {item.exam_cycle_id === cycleId ? "Showing below" : "Open cycle"}
                    </Button>
                    {canPrepare && item.approval_required && item.status === "DRAFT" && (
                      <Button
                        size="sm"
                        variant="secondary"
                        disabled={busy}
                        onClick={() => void sendForApproval(item.exam_cycle_id)}
                      >
                        Send for approval
                      </Button>
                    )}
                    {canPrepare &&
                      !item.approval_required &&
                      !isUniversityExam(item) &&
                      item.status === "DRAFT" &&
                      (canPublish ? (
                        <Button
                          size="sm"
                          variant="secondary"
                          aria-label={`Publish ${item.cycle_name}`}
                          disabled={busy}
                          onClick={() => void publishCycle(item)}
                        >
                          Publish
                        </Button>
                      ) : (
                        <span className="app-approval-muted">{publisherName} publishes it</span>
                      ))}
                    {item.status === "DRAFT" && canChange(item) && (
                      <>
                        <Button
                          size="sm"
                          variant="tertiary"
                          aria-label={`Edit ${item.cycle_name}`}
                          onClick={() => setEditingCycle(item)}
                        >
                          Edit
                        </Button>
                        <Button
                          size="sm"
                          variant="danger"
                          aria-label={`Delete ${item.cycle_name}`}
                          onClick={() => void deleteCycle(item)}
                        >
                          Delete
                        </Button>
                      </>
                    )}
                    {item.status === "PENDING_APPROVAL" && (
                      <span className="app-approval-muted">Waiting for approval</span>
                    )}
                  </div>
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}

      {canPrepare && (
        <Panel title="1. Exam cycle" description="The period in which a set of exams is held.">
          <Form onSubmit={createCycle} className="app-form">
            {cycleErrors.formError && (
              <Notice tone="danger" onDismiss={() => cycleErrors.setFormError(null)}>
                {cycleErrors.formError}
              </Notice>
            )}
            <div className="app-form-grid">
              <InstitutionPicker
                id="exam-institution"
                institutions={institutions}
                value={institutionId}
                loading={institutionsLoading}
                onChange={(next) => {
                  setInstitutionId(next);
                  setAcademicSessionId("");
                  setSemesterId("");
                  setCycleId("");
                  setSchedules([]);
                }}
              />
              <SelectField
                id="exam-session"
                label="Academic session"
                required
                value={academicSessionId}
                disabled={!institutionId || sessions.length === 0}
                error={cycleErrors.fieldErrors.academicSessionId}
                onChange={(e) => {
                  setAcademicSessionId(e.target.value);
                  cycleErrors.clearAll();
                }}
                hint={
                  lookupsLoading
                    ? undefined
                    : institutionId && sessionsFailed
                      ? "The academic sessions could not be loaded for your account. Ask your admin."
                      : institutionId && sessions.length === 0
                      ? "No academic sessions yet. Create one under Academic structure."
                      : chosenSession
                        ? `Runs from ${formatDay(chosenSession.startDate)} to ${formatDay(chosenSession.endDate)}.`
                        : undefined
                }
              >
                <option value="">
                  {lookupsLoading
                    ? "Loading sessions…"
                    : sessions.length === 0
                      ? "No sessions available"
                      : "Choose a session"}
                </option>
                {sessions.map((item) => (
                  <option key={item.academicSessionId} value={item.academicSessionId}>
                    {item.sessionLabel}
                  </option>
                ))}
              </SelectField>
              {semesters.length > 0 && (
                <SelectField
                  id="exam-semester"
                  label="Semester"
                  required
                  value={semesterId}
                  onChange={(e) => setSemesterId(e.target.value)}
                >
                  <option value="">Choose a semester</option>
                  {semesters.map((item) => (
                    <option key={item.semesterId} value={item.semesterId}>
                      {item.label}
                    </option>
                  ))}
                </SelectField>
              )}
              <TextField
                id="exam-name"
                label="Cycle name"
                required
                value={cycleName}
                maxLength={120}
                error={cycleErrors.fieldErrors.name}
                onChange={(e) => {
                  setCycleName(e.target.value);
                  cycleErrors.clearFieldError("name");
                }}
                placeholder="e.g. Mid-term exams 2026"
              />
              <SelectField
                id="exam-type"
                label="Type"
                value={cycleType}
                onChange={(e) => setCycleType(e.target.value)}
              >
                {cycleTypes.map((item) => (
                  <option key={item.value} value={item.value}>
                    {item.label}
                  </option>
                ))}
              </SelectField>
              <TextField
                id="exam-start"
                label="Starts on"
                type="date"
                required
                min={chosenSession?.startDate}
                max={chosenSession?.endDate}
                value={startDate}
                error={cycleErrors.fieldErrors.startDate}
                onChange={(e) => {
                  setStartDate(e.target.value);
                  cycleErrors.clearFieldError("startDate");
                }}
              />
              <TextField
                id="exam-end"
                label="Ends on"
                type="date"
                required
                min={startDate || chosenSession?.startDate}
                max={chosenSession?.endDate}
                value={endDate}
                error={cycleErrors.fieldErrors.endDate}
                onChange={(e) => {
                  setEndDate(e.target.value);
                  cycleErrors.clearFieldError("endDate");
                }}
              />
            </div>
            <div className="app-inline-actions timetable-form-actions">
              <Button
                type="submit"
                busy={busy}
                disabled={busy || !institutionId || !academicSessionId}
              >
                Create cycle
              </Button>
            </div>
          </Form>
        </Panel>
      )}

      {openCycleRow && canPrepare && isUniversityExam(openCycleRow) && !canPlanUniversity && (
        <Notice tone="info">
          {`"${openCycleRow.cycle_name}" is a university exam. Only the Controller of Examinations can change it. You can still choose the invigilators.`}
        </Notice>
      )}

      {openCycleRow && canPrepare && !isUniversityExam(openCycleRow) && !canAddPaper && (
        <Notice tone="info">
          {openCycleRow.status === "PENDING_APPROVAL"
            ? `"${openCycleRow.cycle_name}" is waiting for approval, so its timetable is locked. To change it, cancel the request under Approvals, My requests, or ask the approver to send it back.`
            : approvedCycle
              ? `"${openCycleRow.cycle_name}" is already approved, so no paper can be added. To add one, create a new exam cycle and send it for approval.`
              : openCycleRow.status === "SCHEDULED"
                ? `"${openCycleRow.cycle_name}" is published, so its timetable cannot be changed. Students and parents can see the dates.`
                : `"${openCycleRow.cycle_name}" is closed, so its timetable cannot be changed.`}
        </Notice>
      )}

      {cycleId && canAddPaper && (
        <Panel
          title="2. Add a paper"
          description="Pick the subject, the day and the time. Choose a room if you have one."
        >
          <Form onSubmit={addSchedule} className="app-form">
            {paperErrors.formError && (
              <Notice tone="danger" onDismiss={() => paperErrors.setFormError(null)}>
                {paperErrors.formError}
              </Notice>
            )}
            <div className="app-form-grid">
              <SelectField
                id="exam-course"
                label="Subject"
                required
                value={courseOfferingId}
                disabled={offeringsInSession.length === 0}
                error={paperErrors.fieldErrors.courseOfferingId}
                onChange={(e) => {
                  setCourseOfferingId(e.target.value);
                  paperErrors.clearFieldError("courseOfferingId");
                }}
                hint={
                  !lookupsLoading && offeringsInSession.length === 0
                    ? "No subjects are offered in this session yet. Under Academic structure → Subjects, use 'Teach a subject in a class'."
                    : undefined
                }
              >
                <option value="">
                  {lookupsLoading ? "Loading subjects…" : "Choose a subject"}
                </option>
                {offeringsInSession.map((item) => (
                  <option
                    key={item.courseOfferingId}
                    value={item.courseOfferingId}
                    disabled={scheduledOfferings.has(item.courseOfferingId)}
                  >
                    {offeringLabelById.get(item.courseOfferingId) ?? "Subject"}
                    {scheduledOfferings.has(item.courseOfferingId) ? " (already added)" : ""}
                  </option>
                ))}
              </SelectField>
              <SelectField
                id="exam-room"
                label="Room (optional)"
                value={roomId}
                error={paperErrors.fieldErrors.roomId}
                onChange={(e) => {
                  setRoomId(e.target.value);
                  paperErrors.clearFieldError("roomId");
                }}
                hint={
                  !lookupsLoading && rooms.length === 0
                    ? "No rooms yet. Add them on the Timetable page, Rooms tab."
                    : undefined
                }
              >
                <option value="">No room yet</option>
                {rooms.map((room) => (
                  <option key={room.room_id} value={room.room_id}>
                    {room.room_number}
                  </option>
                ))}
              </SelectField>
              <TextField
                id="exam-date"
                label="Exam date"
                type="date"
                required
                value={examDate}
                min={openCycleRow?.start_date}
                max={openCycleRow?.end_date}
                error={paperErrors.fieldErrors.examDate}
                onChange={(e) => {
                  setExamDate(e.target.value);
                  paperErrors.clearFieldError("examDate");
                }}
              />
              <div className="app-form-grid">
                <TextField
                  id="exam-from"
                  label="Starts"
                  type="time"
                  required
                  value={startTime}
                  error={paperErrors.fieldErrors.startTime}
                  onChange={(e) => {
                    setStartTime(e.target.value);
                    paperErrors.clearFieldError("startTime");
                    paperErrors.clearFieldError("endTime");
                  }}
                />
                <TextField
                  id="exam-to"
                  label="Ends"
                  type="time"
                  required
                  value={endTime}
                  error={paperErrors.fieldErrors.endTime}
                  onChange={(e) => {
                    setEndTime(e.target.value);
                    paperErrors.clearFieldError("endTime");
                  }}
                />
              </div>
              <ExamPatternSelect
                id="exam-pattern"
                patterns={patterns}
                value={patternId}
                error={paperErrors.fieldErrors.examPatternId}
                onChange={(next) => {
                  setPatternId(next);
                  paperErrors.clearAll();
                  const marks = patternMarks(patterns, next);
                  if (marks) {
                    setMaxMarks(marks.maxMarks);
                    setPassMarks(marks.passMarks);
                  }
                }}
              />
              <TextField
                id="exam-max"
                label="Maximum marks"
                type="number"
                required
                min="0.01"
                step="0.01"
                disabled={Boolean(patternId)}
                value={maxMarks}
                error={paperErrors.fieldErrors.maxMarks}
                onChange={(e) => {
                  setMaxMarks(e.target.value);
                  paperErrors.clearFieldError("maxMarks");
                  paperErrors.clearFieldError("passMarks");
                }}
              />
              <TextField
                id="exam-pass"
                label="Pass marks"
                type="number"
                required
                min="0"
                step="0.01"
                disabled={Boolean(patternId)}
                value={passMarks}
                error={paperErrors.fieldErrors.passMarks}
                onChange={(e) => {
                  setPassMarks(e.target.value);
                  paperErrors.clearFieldError("passMarks");
                }}
              />
            </div>
            <div className="app-inline-actions timetable-form-actions">
              {rooms.length === 0 && !lookupsLoading && (
                <Link className="app-link" to="/academic/timetable?tab=rooms">
                  Add rooms
                </Link>
              )}
              <Button type="submit" busy={busy} disabled={busy || !courseOfferingId}>
                Add paper
              </Button>
            </div>
          </Form>
        </Panel>
      )}

      <Panel
        title={openCycleRow ? `Exam timetable: ${openCycleRow.cycle_name}` : "Exam timetable"}
        description={
          canPrepare
            ? "Papers scheduled in this cycle. Invigilators can be changed at any time."
            : "Papers scheduled in this cycle."
        }
      >
        {papersError && schedules.length === 0 && !papersLoading ? (
          <ErrorState
            title="The exam timetable could not be loaded"
            message={papersError}
            action={
              <Button variant="secondary" onClick={() => void loadSchedules()}>
                Try again
              </Button>
            }
          />
        ) : papersLoading && schedules.length === 0 ? (
          <DataTable headers={paperHeaders} loading loadingLabel="Loading the exam timetable" />
        ) : schedules.length === 0 ? (
          <EmptyState
            title={cycleId ? "No papers yet" : "No cycle open"}
            icon="calendar"
            description={
              cycleId
                ? canAddPaper
                  ? "Add the first paper above."
                  : "This cycle has no papers."
                : cyclesLoading
                  ? "Loading your exam cycles."
                  : cycles.length > 0
                    ? "Open an exam cycle above to see its timetable."
                    : canPrepare
                      ? "Create an exam cycle to start building the timetable."
                      : institutionId
                        ? "No exams have been planned here yet."
                        : "Choose a school or college to see its exams."
            }
          />
        ) : (
          <DataTable headers={paperHeaders} ariaLabel="Exam timetable">
            {schedules.map((item) => {
              const label = paperLabel(item);
              const invigilators = item.invigilators ?? [];
              return (
                <tr key={item.exam_schedule_id}>
                  <td>{formatExamDate(item.exam_date)}</td>
                  <td>
                    {item.start_time.slice(0, 5)}–{item.end_time.slice(0, 5)}
                  </td>
                  <td>
                    {label}
                    {item.exam_pattern_name && (
                      <p className="app-hint">Pattern: {item.exam_pattern_name}</p>
                    )}
                  </td>
                  <td>{item.max_marks ?? "—"}</td>
                  <td>{item.pass_marks ?? "—"}</td>
                  <td>
                    {item.room_id
                      ? (roomNameById.get(item.room_id) ?? item.room_number ?? "Room")
                      : "Not assigned"}
                  </td>
                  <td>
                    {invigilators.length > 0
                      ? invigilators.map((person) => person.full_name).join(", ")
                      : "Not assigned"}
                  </td>
                  {!canPrepare && <td>{marksStatus(item)}</td>}
                  {(canPrepare || canEditPapers) && (
                    <td>
                      <div className="app-inline-actions app-inline-actions--row">
                        {canPrepare && (
                          <Button
                            size="sm"
                            variant="secondary"
                            aria-label={`Invigilators for ${label}`}
                            onClick={() => {
                              setInvigilatorError("");
                              setStaffUserId("");
                              setInvigilatorPaperId(item.exam_schedule_id);
                            }}
                          >
                            Invigilators
                          </Button>
                        )}
                        {canEditPapers && (
                          <>
                            <Button
                              size="sm"
                              variant="tertiary"
                              aria-label={`Edit the ${label} paper`}
                              onClick={() => setEditingPaper(item)}
                            >
                              Edit
                            </Button>
                            <Button
                              size="sm"
                              variant="danger"
                              aria-label={`Delete the ${label} paper`}
                              onClick={() => void deletePaper(item)}
                            >
                              Delete
                            </Button>
                          </>
                        )}
                      </div>
                    </td>
                  )}
                </tr>
              );
            })}
          </DataTable>
        )}
      </Panel>

      {tenantId && editingCycle && (
        <ExamCycleEditModal
          tenantId={tenantId}
          cycle={editingCycle}
          typeOptions={cycleTypes}
          minDate={editSession?.startDate}
          maxDate={editSession?.endDate}
          onClose={() => setEditingCycle(null)}
          onSaved={() => {
            setEditingCycle(null);
            toast.success("Exam cycle updated.");
            void loadCycles();
          }}
        />
      )}
      {tenantId && openCycleRow && editingPaper && (
        <ExamPaperEditModal
          tenantId={tenantId}
          cycle={openCycleRow}
          paper={editingPaper}
          paperLabel={paperLabel(editingPaper)}
          rooms={
            rooms.length === 0 && editingPaper.room_id
              ? [{ room_id: editingPaper.room_id, room_number: editingPaper.room_number ?? "Room" }]
              : rooms
          }
          patterns={patterns}
          onClose={() => setEditingPaper(null)}
          onSaved={() => {
            setEditingPaper(null);
            toast.success("Paper updated.");
            void loadSchedules();
          }}
        />
      )}
      {invigilatorPaper && (
        <Modal
          isOpen
          onClose={() => setInvigilatorPaperId("")}
          title={`Invigilators: ${paperLabel(invigilatorPaper)}`}
          description={`${formatExamDate(invigilatorPaper.exam_date)}, ${invigilatorPaper.start_time.slice(0, 5)}–${invigilatorPaper.end_time.slice(0, 5)}. Choose who supervises this paper.`}
          footer={
            <Button variant="secondary" onClick={() => setInvigilatorPaperId("")}>
              Done
            </Button>
          }
        >
          {invigilatorError && <Notice tone="danger">{invigilatorError}</Notice>}
          {(invigilatorPaper.invigilators ?? []).length > 0 && (
            <DataTable
              headers={["Teacher", "Actions"]}
              pagination={false}
              ariaLabel="Invigilators"
              tableClassName="app-table--fit"
            >
              {(invigilatorPaper.invigilators ?? []).map((person) => (
                <tr key={person.staff_user_id}>
                  <td>
                    {person.full_name}
                    {person.account_status === "PENDING_ACTIVATION" && (
                      <p className="app-hint">
                        This teacher has not signed in for the first time yet.
                      </p>
                    )}
                    {person.account_status === "DEACTIVATED" && (
                      <p className="app-hint">
                        This account is deactivated. Choose another teacher.
                      </p>
                    )}
                  </td>
                  <td>
                    <Button
                      size="sm"
                      variant="tertiary"
                      disabled={busy}
                      aria-label={`Remove ${person.full_name}`}
                      onClick={() => void changeInvigilator("remove", person.staff_user_id)}
                    >
                      Remove
                    </Button>
                  </td>
                </tr>
              ))}
            </DataTable>
          )}
          <form
            onSubmit={(event) => {
              event.preventDefault();
              if (staffUserId && !busy) void changeInvigilator("add", staffUserId);
            }}
          >
            <SelectField
              id="exam-invigilator"
              label="Teacher"
              value={staffUserId}
              onChange={(e) => setStaffUserId(e.target.value)}
              hint={
                teachers.length === 0 ? "No teachers could be listed for your role." : undefined
              }
            >
              <option value="">Choose a teacher</option>
              {teachers.map((teacher) => (
                <option key={teacher.staffProfileId} value={teacher.staffProfileId}>
                  {teacher.fullName}
                  {teacher.designation ? ` · ${teacher.designation}` : ""}
                </option>
              ))}
            </SelectField>
            <div className="app-inline-actions">
              <Button type="submit" busy={busy} disabled={!staffUserId || busy}>
                Assign invigilator
              </Button>
            </div>
          </form>
        </Modal>
      )}
      {dialog}
    </div>
  );
}

/** Semester names for every programme of the institution ("B.Tech · Year 1 · Semester 2"); empty for a school. */
async function loadSemesters(tenantId: string, institutionId: string): Promise<SemesterChoice[]> {
  const programs = await institutionService.listPrograms(tenantId, institutionId);
  const perProgram = await Promise.all(
    programs.map(async (program) => {
      const years = await institutionService.listProgramYears(
        tenantId,
        institutionId,
        program.programId,
      );
      const perYear = await Promise.all(
        years.map(async (year) => {
          const rows = await institutionService.listSemesters(
            tenantId,
            institutionId,
            year.programYearId,
          );
          return rows.map((semester) => ({
            semesterId: semester.semesterId,
            label: `${program.programName} · ${year.label} · ${semester.label}`,
          }));
        }),
      );
      return perYear.flat();
    }),
  );
  return perProgram.flat();
}
