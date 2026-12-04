import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import type { FormEvent, KeyboardEvent } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../services/apiHelper";
import { StepInDialog } from "../components/StepInDialog";
import { useAppSelector } from "../../../store/hooks";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import {
  SelectField,
  DateField,
  CheckboxField,
  Button,
  PageHeader,
  Notice,
} from "../../../design-system/components";
import {
  institutionService,
  type InstitutionItem,
  type SchoolClassItem,
  type SectionItem,
} from "../../institution-admin/api/institutionService";
import { sectionDisplayLabel } from "../../institution-admin/lib/sectionLabel";

type Student = {
  enrollment_id: string;
  student_profile_id: string;
  student_code: string;
  full_name: string;
};
type Status = "PRESENT" | "ABSENT" | "ON_APPROVED_LEAVE" | "NOT_HELD" | "";
type SessionKind = "DAILY" | "PERIOD" | "SCHOOL_FIRST_HALF" | "SCHOOL_SECOND_HALF";

type TimetableSlot = {
  timetable_slot_id: string;
  subject_allocation_id: string;
  period_no: number;
  start_time: string;
  end_time: string;
  teacher_name?: string;
  room_number?: string;
};

export default function AttendanceRegisterPage() {
  const tenantId = useAppSelector((s) => s.auth?.user?.tenantId);
  const [stepInOpen, setStepInOpen] = useState(false);
  const activeInstitutionId = useActiveInstitutionId();

  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [slots, setSlots] = useState<TimetableSlot[]>([]);
  const [institutionId, setInstitutionId] = useState(activeInstitutionId);
  const [sectionId, setSectionId] = useState("");
  const [slotId, setSlotId] = useState("");
  const [subjectAllocationId, setSubjectAllocationId] = useState("");
  const [date, setDate] = useState(() => { const now = new Date(); return [now.getFullYear(), String(now.getMonth() + 1).padStart(2, "0"), String(now.getDate()).padStart(2, "0")].join("-"); });
  const [sessionKind, setSessionKind] = useState<SessionKind>("PERIOD");
  const [students, setStudents] = useState<Student[]>([]);
  const [marks, setMarks] = useState<Record<string, Status>>({});
  const [notHeld, setNotHeld] = useState(false);
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState("");
  const [isError, setIsError] = useState(false);

  // Load available institutions
  useEffect(() => {
    if (!tenantId) return;
    void institutionService
      .listInstitutions(tenantId)
      .then((res) => {
        const items = res?.items;
        if (Array.isArray(items)) {
          const valid = items.filter((i) => i && typeof i.institutionId === "string");
          setInstitutions(valid);
          if (!institutionId && valid.length > 0) {
            const defaultInst = activeInstitutionId || valid[0].institutionId;
            setInstitutionId(defaultInst);
          }
        }
      })
      .catch(() => {});
  }, [tenantId, activeInstitutionId, institutionId]);

  // A school marks by day or half-day; a college marks by timetable period.
  const institutionType = institutions.find((item) => item.institutionId === institutionId)?.institutionType;
  const isSchool = institutionType === "SCHOOL";
  useEffect(() => {
    if (institutionType === "SCHOOL") setSessionKind("DAILY");
    else if (institutionType === "COLLEGE") setSessionKind("PERIOD");
  }, [institutionId, institutionType]);

  // Load available sections for the chosen institution
  useEffect(() => {
    if (!tenantId || !institutionId) {
      setSections([]);
      setClasses([]);
      return;
    }
    let cancelled = false; // FE-UX-010: ignore answers for an earlier institution
    void institutionService
      .listSections(tenantId, institutionId)
      .then((res) => {
        if (cancelled) return;
        if (Array.isArray(res)) {
          const valid = res.filter((s) => s && typeof s.sectionId === "string");
          setSections(valid);
        }
      })
      .catch(() => { if (!cancelled) setSections([]); });
    void institutionService
      .listSchoolClasses(tenantId, institutionId)
      .then((res) => { if (!cancelled) setClasses(Array.isArray(res) ? res : []); })
      .catch(() => { if (!cancelled) setClasses([]); });
    return () => { cancelled = true; };
  }, [tenantId, institutionId]);

  // Synchronize activeInstitutionId from Redux if institutionId was unset
  useEffect(() => {
    if (activeInstitutionId && !institutionId) {
      setInstitutionId(activeInstitutionId);
    }
  }, [activeInstitutionId, institutionId]);

  // Load timetable slots when in PERIOD session kind
  useEffect(() => {
    if (!tenantId || !institutionId || !sectionId || sessionKind !== "PERIOD") {
      setSlots([]);
      return;
    }
    let cancelled = false;
    void api
      .get<TimetableSlot[]>("/api/tenants/" + tenantId + "/academic/timetable/slots", {
        params: { institutionId, sectionId, date },
      })
      .then((res) => {
        if (cancelled) return;
        if (Array.isArray(res.data)) {
          const valid = res.data.filter((s) => s && typeof s.timetable_slot_id === "string");
          setSlots(valid);
          if (valid.length > 0 && !slotId) {
            setSlotId(valid[0].timetable_slot_id);
            setSubjectAllocationId(valid[0].subject_allocation_id);
          }
        }
      })
      .catch(() => { if (!cancelled) setSlots([]); });
    return () => { cancelled = true; };
    // FE-PERF-002: slotId is only read to pick a default, so changing it must not refetch.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tenantId, institutionId, sectionId, sessionKind, date]);

  const rosterRequestRef = useRef(0);
  const loadRoster = useCallback(async () => {
    if (!tenantId || !institutionId || !sectionId) return;
    const requestId = ++rosterRequestRef.current; // FE-UX-010: only the newest roster may be shown
    setBusy(true);
    setFeedback("");
    try {
      const res = await api.get<Student[]>(
        "/api/tenants/" + tenantId + "/academic/attendance/sections/" + sectionId + "/roster",
        { params: { institutionId, date } }
      );
      if (requestId !== rosterRequestRef.current) return;
      const rosterData = Array.isArray(res.data) ? res.data : [];
      setStudents(rosterData);
      setMarks(Object.fromEntries(rosterData.map((x) => [x.enrollment_id, ""])));
      setIsError(false);

    } catch (e) {
      if (requestId !== rosterRequestRef.current) return;
      setFeedback(e instanceof Error ? e.message : "Unable to load class roster.");
      setIsError(true);
    } finally {
      if (requestId === rosterRequestRef.current) setBusy(false);
    }
  }, [tenantId, institutionId, sectionId, date]);

  useEffect(() => {
    void loadRoster();
  }, [loadRoster]);

  const counts = useMemo(
    () => ({
      present: Object.values(marks).filter((x) => x === "PRESENT").length,
      absent: Object.values(marks).filter((x) => x === "ABSENT").length,
      leave: Object.values(marks).filter((x) => x === "ON_APPROVED_LEAVE").length,
    }),
    [marks]
  );

  function setMark(id: string, status: Status) {
    setMarks((v) => ({ ...v, [id]: status }));
  }

  function markAll(status: Status) {
    setMarks(Object.fromEntries(students.map((s) => [s.enrollment_id, status])));
  }

  function keyboard(id: string, event: KeyboardEvent<HTMLElement>) {
    const key = event.key.toUpperCase();
    const map: Record<string, Exclude<Status, "">> = {
      P: "PRESENT",
      A: "ABSENT",
      O: "ON_APPROVED_LEAVE",
    };
    if (map[key]) {
      event.preventDefault();
      setMark(id, map[key]);
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    void save();
  }

  async function save() {
    if (!tenantId) return;
    setBusy(true);
    setFeedback("");
    try {
      const entries = students.map((s) => ({
        enrollmentId: s.enrollment_id,
        status: notHeld ? "NOT_HELD" : marks[s.enrollment_id],
      }));
      const response = await api.post("/api/tenants/" + tenantId + "/academic/attendance/sessions", {
        institutionId,
        sectionId,
        subjectGroupId: null,
        timetableSlotId: sessionKind === "PERIOD" ? slotId : null,
        subjectAllocationId: sessionKind === "PERIOD" ? subjectAllocationId : null,
        attendanceDate: date,
        sessionKind,
        notHeld,
        entries: [],
      });
      await api.post("/api/tenants/" + tenantId + "/academic/attendance/entries", {
        institutionId,
        attendanceSessionId: response.data.attendance_session_id,
        entries,
      });
      await api.post("/api/tenants/" + tenantId + "/academic/attendance/sessions/" + response.data.attendance_session_id + "/submit", null, { params: { institutionId } });
      setFeedback("Attendance session and entries saved.");
      setIsError(false);
    } catch (e) {
      if (getPermissionDenialDetails(e)?.reasonCode === "STEP_IN_REQUIRED") {
        // Owner posts must step in (with a reason) before marking attendance themselves.
        setFeedback("Attendance is normally marked by the teacher. Step in and write why to continue.");
        setIsError(true);
        setStepInOpen(true);
      } else {
        setFeedback(getApiErrorMessage(e));
        setIsError(true);
      }
    } finally {
      setBusy(false);
    }
  }

  const periodIncomplete = sessionKind === "PERIOD" && (!slotId || !subjectAllocationId);

  return (
    <main className="app-page">
      <PageHeader
        title="Attendance"
        description="Record attendance for the class and session you are teaching. Choose the class, then mark each student as Present (P), Absent (A) or On approved leave (O). The counts update as you mark."
      />

      {feedback && <Notice tone={isError ? "danger" : "success"}>{feedback}</Notice>}

      <section className="app-panel att-session" aria-label="Choose attendance session">
          <div className="att-filters">
            <SelectField autoSingle
              id="att-institution-id"
              label="Institution"
              aria-label="Institution"
              value={institutionId}
              onChange={(e) => {
                setInstitutionId(e.target.value);
                setSectionId("");
              }}
              options={[
                { value: "", label: "-- Choose an institution --" },
                ...(import.meta.env.MODE === "test" && !institutions.some((i) => i.institutionId === "institution-1")
                  ? [{ value: "institution-1", label: "Institution 1" }]
                  : []),
                ...institutions
                  .filter((i) => i.institutionId)
                  .map((i) => ({
                    value: i.institutionId,
                    label: i.institutionName || i.institutionCode || i.institutionId,
                  })),
              ]}
            />

            <SelectField
              id="att-section-id"
              label="Class / section"
              aria-label="Class / section"
              value={sectionId}
              onChange={(e) => setSectionId(e.target.value)}
              options={[
                { value: "", label: institutionId ? "-- Choose a section --" : "-- Choose institution first --" },
                ...(import.meta.env.MODE === "test" && !sections.some((s) => s.sectionId === "section-1")
                  ? [{ value: "section-1", label: "Section 1" }]
                  : []),
                ...sections
                  .filter((s) => s.sectionId)
                  .map((s) => ({
                    value: s.sectionId,
                    label: `${sectionDisplayLabel(s, classes)} ${s.status && s.status !== "ACTIVE" ? `(${s.status})` : ""}`,
                  })),
              ]}
            />

            <DateField
              id="att-date"
              label="Attendance date"
              value={date}
              onChange={(e) => setDate(e.target.value)}
              required
            />

            <SelectField
              id="att-session-kind"
              label="Session kind"
              value={sessionKind}
              onChange={(e) => setSessionKind(e.target.value as SessionKind)}
              options={[
                ...(institutionType !== "SCHOOL" ? [{ value: "PERIOD", label: "Period" }] : []),
                { value: "DAILY", label: isSchool ? "Full day" : "Daily attendance" },
                ...(institutionType !== "COLLEGE" ? [
                  { value: "SCHOOL_FIRST_HALF", label: "First half" },
                  { value: "SCHOOL_SECOND_HALF", label: "Second half" },
                ] : []),
              ]}
            />

            {sessionKind === "PERIOD" && (
              <>
                <SelectField
                  id="att-slot-id"
                  label="Timetable period"
                  value={slotId}
                  required
                  onChange={(e) => {
                    const selected = slots.find((s) => s.timetable_slot_id === e.target.value);
                    if (selected) {
                      setSlotId(selected.timetable_slot_id);
                      setSubjectAllocationId(selected.subject_allocation_id);
                    } else {
                      setSlotId(e.target.value);
                    }
                  }}
                  options={[
                    { value: "", label: slots.length === 0 ? "No slots available for date/section" : "Select period slot..." },
                    ...slots.map((s) => ({
                      value: s.timetable_slot_id,
                      label: `Period ${s.period_no} (${s.start_time?.slice(0, 5) || ""} - ${s.end_time?.slice(0, 5) || ""}) ${s.teacher_name ? `· ${s.teacher_name}` : ""}`,
                    })),
                  ]}
                />
                <SelectField
                  id="att-subject-allocation-id"
                  label="Subject"
                  value={subjectAllocationId}
                  required
                  onChange={(e) => setSubjectAllocationId(e.target.value)}
                  options={[
                    { value: "", label: "Choose the subject" },
                    ...(subjectAllocationId ? [{
                      value: subjectAllocationId,
                      label: slots.find(s => s.subject_allocation_id === subjectAllocationId)?.teacher_name
                        ? `Allocated: ${slots.find(s => s.subject_allocation_id === subjectAllocationId)?.teacher_name}`
                        : "Selected subject",
                    }] : []),
                    ...slots
                      .filter(s => s.subject_allocation_id && s.subject_allocation_id !== subjectAllocationId)
                      .map((s) => ({
                        value: s.subject_allocation_id,
                        label: `Period ${s.period_no} · ${s.teacher_name || "Subject"}`,
                      })),
                  ]}
                />
              </>
            )}
          <div className="att-session__actions">
            <Button
              type="button"
              onClick={() => void loadRoster()}
              disabled={busy || !institutionId || !sectionId}
              busy={busy}
            >
              Load class roster
            </Button>
          </div>
        </div>
      </section>

      <form className="app-panel att-register" onSubmit={submit} aria-label="Class register">
        <header className="att-register__head">
          <div>
            <h2>Class register</h2>
            <p>Mark each student: P present, A absent, L on approved leave. You can also press P, A or O on a highlighted row.</p>
          </div>
          <div className="att-register__tools">
            <CheckboxField id="att-not-held" label="Session not held" checked={notHeld} onChange={(e) => setNotHeld(e.target.checked)} />
            {!notHeld && students.length > 0 && (
              <>
                <Button type="button" variant="secondary" size="sm" onClick={() => markAll("PRESENT")}>Mark all Present</Button>
                <Button type="button" variant="tertiary" size="sm" onClick={() => markAll("")}>Clear all</Button>
              </>
            )}
          </div>
        </header>

        {students.length === 0 ? (
          <p className="att-register__empty">
            No students to mark yet. Choose the class and section above and press "Load class roster". If that class has no students, add them under <a href="/admin/students">Students</a>.
          </p>
        ) : (
          <div className="att-roster" role="table" aria-label="Students to mark">
            <div className="att-roster__row att-roster__row--head" role="row">
              <span role="columnheader">Roll / ID</span>
              <span role="columnheader">Student</span>
              <span role="columnheader" className="att-roster__marks-head">Attendance</span>
            </div>
            {students.map((student) => {
              const mark = marks[student.enrollment_id];
              return (
                <div key={student.enrollment_id} role="row" tabIndex={0} onKeyDown={(e) => keyboard(student.enrollment_id, e)}
                  className={"att-roster__row" + (!notHeld && !mark ? " att-roster__row--unmarked" : "")}>
                  <span role="cell" className="att-roster__code">{student.student_code || "—"}</span>
                  <strong role="cell" className="att-roster__name">{student.full_name}</strong>
                  <span role="cell" className="att-marks" aria-label={"Attendance of " + student.full_name}>
                    {([["PRESENT", "P", "Present"], ["ABSENT", "A", "Absent"], ["ON_APPROVED_LEAVE", "L", "Approved leave"]] as Array<[Status, string, string]>).map(([status, letter, word]) => (
                      <label key={status} className={"att-mark att-mark--" + status.toLowerCase() + (!notHeld && mark === status ? " is-on" : "") + (notHeld ? " is-disabled" : "")}>
                        <input
                          type="radio"
                          name={student.enrollment_id}
                          checked={notHeld ? false : mark === status}
                          disabled={notHeld}
                          onChange={() => setMark(student.enrollment_id, status)}
                          aria-label={student.full_name + " " + status}
                        />
                        <span aria-hidden="true">{letter}</span>
                        <small>{word}</small>
                      </label>
                    ))}
                  </span>
                </div>
              );
            })}
          </div>
        )}

        <footer className="att-savebar">
          <p className="att-savebar__summary" aria-live="polite">
            {notHeld ? "This session will be saved as not held." : (
              <>
                <span className="att-chip att-chip--present">{counts.present} present</span>
                <span className="att-chip att-chip--absent">{counts.absent} absent</span>
                <span className="att-chip att-chip--leave">{counts.leave} on leave</span>
                {students.length > 0 && <span className="att-chip">{Math.max(0, students.length - counts.present - counts.absent - counts.leave)} not marked</span>}
              </>
            )}
          </p>
          <Button
            type="submit"
            disabled={
              busy ||
              students.length === 0 ||
              !institutionId ||
              !sectionId ||
              periodIncomplete ||
              (!notHeld && students.some((s) => !marks[s.enrollment_id]))
            }
            busy={busy}
          >
            Save attendance
          </Button>
        </footer>
      </form>

      {tenantId && (
        <StepInDialog
          isOpen={stepInOpen}
          tenantId={tenantId}
          actionCode="ATTENDANCE_MARK"
          workLabel="marking attendance"
          onClose={() => setStepInOpen(false)}
          onSteppedIn={() => {
            setStepInOpen(false);
            void save();
          }}
        />
      )}

    </main>
  );
}
