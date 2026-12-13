import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import {
  Form,
  Button,
  DataTable,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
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

type Room = { room_id: string; room_number: string };
type SemesterChoice = { semesterId: string; label: string };
type CycleRow = {
  exam_cycle_id: string;
  cycle_name: string;
  cycle_type: string;
  start_date: string;
  end_date: string;
  status: string;
  approval_required?: boolean;
};
type ScheduleRow = {
  exam_schedule_id: string;
  exam_date: string;
  start_time: string;
  end_time: string;
  course_offering_id: string;
  room_id: string | null;
};

const CYCLE_TYPES = [
  { value: "INTERNAL", label: "Internal" },
  { value: "MID_TERM", label: "Mid-term" },
  { value: "FINAL_SEMESTER", label: "Final semester" },
];

/**
 * Show a date the way the person's clock reads it. A plain "2026-12-10" stays as it is.
 * A timestamp such as "2026-12-09T18:30:00.000Z" is converted to local time, so it shows Dec 10 in India
 * instead of the UTC day before.
 */
function formatExamDate(value: string | null | undefined): string {
  if (!value) return "";
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) {
    const [year, month, day] = value.split("-").map(Number);
    return new Date(year, month - 1, day).toLocaleDateString();
  }
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime()) ? value : parsed.toLocaleDateString();
}

/**
 * Exam scheduling in two steps: create the exam cycle, then schedule each paper in it. Everything that used
 * to be a typed ID (institution, session, semester, course, room, invigilator) is now chosen by name.
 */
export default function ExamSchedulePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);

  const { institutions } = useInstitutions(tenantId);
  // lookups
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [semesters, setSemesters] = useState<SemesterChoice[]>([]);
  const [offerings, setOfferings] = useState<CourseOfferingItem[]>([]);
  const [subjects, setSubjects] = useState<SubjectItem[]>([]);
  const [schoolClasses, setSchoolClasses] = useState<SchoolClassItem[]>([]);
  const [rooms, setRooms] = useState<Room[]>([]);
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
  const [cycles, setCycles] = useState<CycleRow[]>([]);

  // step 2: a paper in the cycle
  const [courseOfferingId, setCourseOfferingId] = useState("");
  const [examDate, setExamDate] = useState("");
  const [startTime, setStartTime] = useState("");
  const [endTime, setEndTime] = useState("");
  const [maxMarks, setMaxMarks] = useState("100");
  const [passMarks, setPassMarks] = useState("40");
  const [roomId, setRoomId] = useState("");
  const [scheduleId, setScheduleId] = useState("");
  const [staffUserId, setStaffUserId] = useState("");
  const [schedules, setSchedules] = useState<ScheduleRow[]>([]);

  const [feedback, setFeedback] = useState<{ tone: "info" | "danger"; message: string } | null>(
    null,
  );
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!institutionId && activeInstitutionId) setInstitutionId(activeInstitutionId);
  }, [activeInstitutionId, institutionId]);

  // everything that depends on the chosen institution
  useEffect(() => {
    if (!tenantId || !institutionId) {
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
    void Promise.allSettled([
      institutionService.listAcademicSessions(tenantId, institutionId),
      institutionService.listCourseOfferings(tenantId, institutionId),
      institutionService.listSubjects(tenantId, institutionId),
      api
        .get<Room[]>(`/api/tenants/${tenantId}/timetable/rooms`, { params: { institutionId } })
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
        setOfferings(offeringRows.status === "fulfilled" ? offeringRows.value : []);
        setSubjects(subjectRows.status === "fulfilled" ? subjectRows.value : []);
        setSchoolClasses(classRows.status === "fulfilled" ? classRows.value : []);
        setRooms(roomRows.status === "fulfilled" ? roomRows.value : []);
        setTeachers(teacherRows.status === "fulfilled" ? teacherRows.value : []);
        setSemesters(semesterRows.status === "fulfilled" ? semesterRows.value : []);
      },
    );
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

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
  const offeringsInSession = offerings.filter(
    (item) => !academicSessionId || item.academicSessionId === academicSessionId,
  );

  async function createCycle(event: FormEvent) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true);
    setFeedback(null);
    try {
      const response = await api.post(`/api/tenants/${tenantId}/academic/exams/cycles`, {
        institutionId,
        academicSessionId,
        semesterId: semesterId || null,
        name: cycleName,
        cycleType,
        startDate,
        endDate,
      });
      setCycleId(response.data.exam_cycle_id);
      void loadCycles();
      setFeedback({ tone: "info", message: "Exam cycle created. Now add the papers below." });
    } catch (error) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(error) });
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
      try {
        const response = await api.get<CycleRow[]>(
          `/api/tenants/${tenantId}/academic/exams/cycles`,
          { params: { institutionId: forInstitutionId } },
        );
        setCycles(response.data);
      } catch {
        setCycles([]);
      }
    },
    [tenantId, institutionId],
  );

  useEffect(() => {
    void loadCycles();
  }, [loadCycles]);

  async function sendForApproval(id: string) {
    if (!tenantId) return;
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

  async function openCycle(id: string) {
    setCycleId(id);
    setScheduleId("");
    setFeedback(null);
    try {
      await loadSchedules(id);
    } catch (error) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(error) });
    }
  }

  async function loadSchedules(forCycleId = cycleId) {
    if (!tenantId || !forCycleId) return;
    const response = await api.get<ScheduleRow[]>(
      `/api/tenants/${tenantId}/academic/exams/cycles/${forCycleId}/schedules`,
    );
    setSchedules(response.data);
  }

  async function addSchedule(event: FormEvent) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true);
    setFeedback(null);
    try {
      const response = await api.post(`/api/tenants/${tenantId}/academic/exams/schedules`, {
        examCycleId: cycleId,
        courseOfferingId,
        examDate,
        startTime,
        endTime,
        maxMarks: Number(maxMarks),
        passMarks: Number(passMarks),
        roomId: roomId || null,
      });
      setScheduleId(response.data.exam_schedule_id);
      setFeedback({ tone: "info", message: "Exam scheduled." });
      await loadSchedules();
    } catch (error) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(error) });
    } finally {
      setBusy(false);
    }
  }

  async function assignInvigilator() {
    if (!tenantId || !scheduleId || !staffUserId) return;
    try {
      await api.post(
        `/api/tenants/${tenantId}/academic/exams/schedules/${scheduleId}/invigilators/${staffUserId}`,
      );
      setFeedback({ tone: "info", message: "Invigilator assigned." });
    } catch (error) {
      setFeedback({ tone: "danger", message: getApiErrorMessage(error) });
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Exams"
        description="Plan your exams step by step. First create an exam cycle, such as internal, mid-term or final. Then add each paper with its subject, date and time, and choose an invigilator."
      />

      {feedback && (
        <Notice tone={feedback.tone} onDismiss={() => setFeedback(null)}>
          {feedback.message}
        </Notice>
      )}

      <Panel title="1. Exam cycle" description="The period in which a set of exams is held.">
        <Form onSubmit={createCycle} className="app-form">
          <div className="app-form-grid">
            <InstitutionPicker
              id="exam-institution"
              institutions={institutions}
              value={institutionId}
              onChange={setInstitutionId}
            />
            <SelectField
              id="exam-session"
              label="Academic session"
              required
              value={academicSessionId}
              disabled={!institutionId || sessions.length === 0}
              onChange={(e) => setAcademicSessionId(e.target.value)}
              hint={
                institutionId && sessions.length === 0
                  ? "No academic sessions yet. Create one under Academic structure."
                  : undefined
              }
            >
              <option value="">
                {sessions.length === 0 ? "No sessions available" : "Choose a session"}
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
              onChange={(e) => setCycleName(e.target.value)}
              placeholder="e.g. Mid-term exams 2026"
            />
            <SelectField
              id="exam-type"
              label="Type"
              value={cycleType}
              onChange={(e) => setCycleType(e.target.value)}
            >
              {CYCLE_TYPES.map((item) => (
                <option key={item.value} value={item.value}>
                  {item.value === "FINAL_SEMESTER" && semesters.length === 0
                    ? "Final exam"
                    : item.label}
                </option>
              ))}
            </SelectField>
            <TextField
              id="exam-start"
              label="Starts on"
              type="date"
              required
              value={startDate}
              onChange={(e) => setStartDate(e.target.value)}
            />
            <TextField
              id="exam-end"
              label="Ends on"
              type="date"
              required
              min={startDate}
              value={endDate}
              onChange={(e) => setEndDate(e.target.value)}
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

      {cycles.length > 0 && (
        <Panel
          title="Your exam cycles"
          description="Open a cycle to add papers or see its timetable."
        >
          <DataTable headers={["Cycle", "Type", "Dates", "Status", ""]}>
            {cycles.map((item) => (
              <tr key={item.exam_cycle_id}>
                <td>
                  <strong>{item.cycle_name}</strong>
                </td>
                <td>
                  {item.cycle_type === "FINAL_SEMESTER" && semesters.length === 0
                    ? "Final exam"
                    : (CYCLE_TYPES.find((type) => type.value === item.cycle_type)?.label ??
                      item.cycle_type)}
                </td>
                <td>
                  {formatExamDate(item.start_date)} to {formatExamDate(item.end_date)}
                </td>
                <td>
                  <StatusBadge status={item.status} />
                </td>
                <td>
                  {item.approval_required && item.status === "DRAFT" && (
                    <Button
                      size="sm"
                      variant="secondary"
                      disabled={busy}
                      onClick={() => void sendForApproval(item.exam_cycle_id)}
                    >
                      Send for approval
                    </Button>
                  )}{" "}
                  {item.status === "PENDING_APPROVAL" && (
                    <span className="app-approval-muted">Waiting for approval</span>
                  )}{" "}
                  <Button
                    size="sm"
                    variant={item.exam_cycle_id === cycleId ? "primary" : "secondary"}
                    onClick={() => void openCycle(item.exam_cycle_id)}
                  >
                    {item.exam_cycle_id === cycleId ? "Open" : "Open cycle"}
                  </Button>
                </td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}

      {cycleId && (
        <Panel
          title="2. Add a paper"
          description="Pick the subject, the day and the time. Choose a room if you have one."
        >
          <Form onSubmit={addSchedule} className="app-form">
            <div className="app-form-grid">
              <SelectField
                id="exam-course"
                label="Subject"
                required
                value={courseOfferingId}
                disabled={offeringsInSession.length === 0}
                onChange={(e) => setCourseOfferingId(e.target.value)}
                hint={
                  offeringsInSession.length === 0
                    ? "No subjects are offered in this session yet. Under Academic structure → Subjects, use 'Teach a subject in a class'."
                    : undefined
                }
              >
                <option value="">Choose a subject</option>
                {offeringsInSession.map((item) => (
                  <option key={item.courseOfferingId} value={item.courseOfferingId}>
                    {offeringLabelById.get(item.courseOfferingId) ?? "Subject"}
                  </option>
                ))}
              </SelectField>
              <SelectField
                id="exam-room"
                label="Room (optional)"
                value={roomId}
                onChange={(e) => setRoomId(e.target.value)}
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
                onChange={(e) => setExamDate(e.target.value)}
              />
              <div className="app-form-grid">
                <TextField
                  id="exam-from"
                  label="Starts"
                  type="time"
                  required
                  value={startTime}
                  onChange={(e) => setStartTime(e.target.value)}
                />
                <TextField
                  id="exam-to"
                  label="Ends"
                  type="time"
                  required
                  value={endTime}
                  onChange={(e) => setEndTime(e.target.value)}
                />
              </div>
              <TextField
                id="exam-max"
                label="Maximum marks"
                type="number"
                min="0.01"
                step="0.01"
                value={maxMarks}
                onChange={(e) => setMaxMarks(e.target.value)}
              />
              <TextField
                id="exam-pass"
                label="Pass marks"
                type="number"
                min="0"
                step="0.01"
                value={passMarks}
                onChange={(e) => setPassMarks(e.target.value)}
              />
            </div>
            <div className="app-inline-actions timetable-form-actions">
              <Button variant="secondary" onClick={() => void loadSchedules()}>
                Refresh list
              </Button>
              <Button type="submit" busy={busy} disabled={busy || !courseOfferingId}>
                Add paper
              </Button>
            </div>
          </Form>
        </Panel>
      )}

      {scheduleId && (
        <Panel title="3. Invigilator" description="Who will supervise the paper you just added.">
          <div className="app-form">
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
            <div className="app-inline-actions timetable-form-actions">
              <Button onClick={() => void assignInvigilator()} disabled={!staffUserId}>
                Assign invigilator
              </Button>
            </div>
          </div>
        </Panel>
      )}

      <Panel title="Exam timetable" description="Papers scheduled in this cycle.">
        {schedules.length === 0 ? (
          <EmptyState
            title="No papers yet"
            icon="calendar"
            description={
              cycleId
                ? "Add the first paper above."
                : "Create an exam cycle to start building the timetable."
            }
          />
        ) : (
          <DataTable headers={["Date", "Time", "Subject", "Room"]}>
            {schedules.map((item) => (
              <tr key={item.exam_schedule_id}>
                <td>{formatExamDate(item.exam_date)}</td>
                <td>
                  {item.start_time.slice(0, 5)}–{item.end_time.slice(0, 5)}
                </td>
                <td>{subjectNameByOffering.get(item.course_offering_id) ?? "Subject"}</td>
                <td>
                  {item.room_id ? (roomNameById.get(item.room_id) ?? "Room") : "Not assigned"}
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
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
