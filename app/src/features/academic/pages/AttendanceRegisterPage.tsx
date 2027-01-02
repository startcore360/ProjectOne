import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import type { FormEvent } from "react";
import { Link, useSearchParams } from "react-router-dom";
import api from "../../../services/axios";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../services/apiHelper";
import { attendanceRulesApi, type MarkingPattern } from "../api/attendanceRulesApi";
import { StepInDialog } from "../components/StepInDialog";
import {
  AttendanceRosterRow,
  type AttendanceStatus as Status,
  type RosterStudent as Student,
} from "../components/AttendanceRosterRow";
import { useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import {
  Form,
  SelectField,
  DateField,
  CheckboxField,
  Button,
  DataTable,
  PageHeader,
  Panel,
  Notice,
  SkeletonCard,
  useConfirm,
} from "../../../design-system/components";
import {
  institutionService,
  type SchoolClassItem,
  type SectionItem,
} from "../../institution-admin/api/institutionService";
import { downloadCsv, printAsPdf, type ExportColumn } from "../../../components/common/exportList";
import { sectionDisplayLabel } from "../../institution-admin/lib/sectionLabel";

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

const OWNER_POSTS = ["MANAGEMENT", "UNIVERSITY_ADMIN", "SCHOOL_ADMIN", "COLLEGE_ADMIN"];
const localToday = () => {
  const now = new Date();
  return [
    now.getFullYear(),
    String(now.getMonth() + 1).padStart(2, "0"),
    String(now.getDate()).padStart(2, "0"),
  ].join("-");
};
const STATUS_TEXT: Record<string, string> = {
  PRESENT: "Present",
  ABSENT: "Absent",
  ON_APPROVED_LEAVE: "On approved leave",
  NOT_HELD: "Session not held",
};

export default function AttendanceRegisterPage() {
  const tenantId = useAppSelector((s) => s.auth?.user?.tenantId);
  // TC-28: only roles with this right (teachers) can raise a correction; others are told who can.
  const canRequestCorrection = useAppSelector(
    (s) => s.tenantPermissions?.current?.allowedActions?.includes("ATTENDANCE_CORRECTION_REQUEST") ?? false,
  );
  // DOC-3: a Principal looks at attendance and exports it; teachers mark it. Owner posts keep the form because
  // they may step in with a written reason. Until the rights are known the form stays; the server decides anyway.
  const canMark = useAppSelector((s) => {
    const current = s.tenantPermissions?.current;
    if (!current) return true;
    return (
      (current.allowedActions ?? []).includes("ATTENDANCE_MARK") ||
      OWNER_POSTS.includes(current.activeRoleCode ?? "")
    );
  });
  const [stepInOpen, setStepInOpen] = useState(false);
  const activeInstitutionId = useActiveInstitutionId();

  const { institutions: allInstitutions } = useInstitutions(tenantId);
  const institutions = useMemo(
    () => allInstitutions.filter((i) => i && typeof i.institutionId === "string"),
    [allInstitutions],
  );
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [slots, setSlots] = useState<TimetableSlot[]>([]);
  // A dashboard row may open the register on one class.
  const [query] = useSearchParams();
  const [institutionId, setInstitutionId] = useState(query.get("institution") || activeInstitutionId);
  const [sectionId, setSectionId] = useState(query.get("section") ?? "");
  const [slotId, setSlotId] = useState("");
  const [subjectAllocationId, setSubjectAllocationId] = useState("");
  const [date, setDate] = useState(localToday);
  const today = localToday();
  const [sessionKind, setSessionKind] = useState<SessionKind>("PERIOD");
  const [students, setStudents] = useState<Student[]>([]);
  const [marks, setMarks] = useState<Record<string, Status>>({});
  const [notHeld, setNotHeld] = useState(false);
  // A submitted register is changed only through an attendance correction, so Save is switched off for it (QA-032).
  const [alreadySubmitted, setAlreadySubmitted] = useState(false);
  // The register just sent from this screen. It stays read-only until another class, date or period is chosen.
  const [submittedKey, setSubmittedKey] = useState("");
  const [loadedMarks, setLoadedMarks] = useState<Record<string, Status>>({});
  const [sectionsState, setSectionsState] = useState<"loading" | "ready" | "error">("loading");
  const { confirm, dialog: confirmDialog } = useConfirm();
  // A period and its subject belong to one class and date.
  const clearPeriod = () => {
    setSlotId("");
    setSubjectAllocationId("");
  };
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState("");
  const [isError, setIsError] = useState(false);

  // Start on the user's own institution, or the first one they can use.
  useEffect(() => {
    if (!institutionId && institutions.length > 0) {
      setInstitutionId(activeInstitutionId || institutions[0].institutionId);
    }
  }, [institutions, institutionId, activeInstitutionId]);

  // A school marks by day or half-day; a college marks by timetable period.
  const institutionType = institutions.find(
    (item) => item.institutionId === institutionId,
  )?.institutionType;
  const isSchool = institutionType === "SCHOOL";
  useEffect(() => {
    if (institutionType === "SCHOOL") setSessionKind("DAILY");
    else if (institutionType === "COLLEGE") setSessionKind("PERIOD");
  }, [institutionId, institutionType]);

  // The school may fix how the daily register is taken (attendance rules). If that cannot be read, every choice stays;
  // the server refuses a wrong one.
  const [pattern, setPattern] = useState<MarkingPattern>("TEACHER_CHOICE");
  useEffect(() => {
    setPattern("TEACHER_CHOICE");
    if (!tenantId || !institutionId || institutionType !== "SCHOOL") return;
    let cancelled = false;
    attendanceRulesApi
      .pattern(tenantId, institutionId)
      .then((saved) => {
        if (cancelled || !saved) return;
        setPattern(saved);
        if (saved === "TWICE_DAILY") {
          setSessionKind((kind) => (kind === "DAILY" ? "SCHOOL_FIRST_HALF" : kind));
        }
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [tenantId, institutionId, institutionType]);

  // Load available sections for the chosen institution
  useEffect(() => {
    if (!tenantId || !institutionId) {
      setSections([]);
      setClasses([]);
      return;
    }
    let cancelled = false; // FE-UX-010: ignore answers for an earlier institution
    setSectionsState("loading");
    void institutionService
      .listSections(tenantId, institutionId)
      .then((res) => {
        if (cancelled) return;
        if (Array.isArray(res)) {
          // TC-28: archived sections are not offered for new attendance (a missing status is treated as active).
          const valid = res.filter((s) => s && typeof s.sectionId === "string" && (!s.status || s.status === "ACTIVE"));
          setSections(valid);
        }
        setSectionsState("ready");
      })
      .catch(() => {
        if (cancelled) return;
        setSections([]);
        setSectionsState("error");
      });
    void institutionService
      .listSchoolClasses(tenantId, institutionId)
      .then((res) => {
        if (!cancelled) setClasses(Array.isArray(res) ? res : []);
      })
      .catch(() => {
        if (!cancelled) setClasses([]);
      });
    return () => {
      cancelled = true;
    };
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
          if (valid.length > 0) {
            // Only fills a default; a period the teacher already chose is kept.
            setSlotId((current) => current || valid[0].timetable_slot_id);
            setSubjectAllocationId((current) => current || valid[0].subject_allocation_id);
          }
        }
      })
      .catch(() => {
        if (!cancelled) setSlots([]);
      });
    return () => {
      cancelled = true;
    };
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
        { params: { institutionId, date } },
      );
      if (requestId !== rosterRequestRef.current) return;
      const rosterData = Array.isArray(res.data) ? res.data : [];
      // Marks already saved for this class, date and session show again after a reload (QA-021). Before, the
      // page read only the roster, so saved attendance looked "not marked". A failed read just leaves them blank.
      const saved: Record<string, Status> = {};
      let submitted = false;
      if (sessionKind !== "PERIOD") {
        try {
          const reg = await api.get<Array<{ session_kind?: string; enrollment_id?: string; attendance_status?: string; submitted_at?: string | null }>>(
            "/api/tenants/" + tenantId + "/academic/attendance/register",
            { params: { institutionId, sectionId, date } },
          );
          for (const row of Array.isArray(reg.data) ? reg.data : []) {
            if (row.session_kind === sessionKind && row.enrollment_id && row.attendance_status) {
              saved[row.enrollment_id] = row.attendance_status as Status;
            }
            if (row.session_kind === sessionKind && row.submitted_at) submitted = true;
          }
        } catch {
          /* keep blank marks */
        }
        if (requestId !== rosterRequestRef.current) return;
      }
      setStudents(rosterData);
      setAlreadySubmitted(submitted);
      const next = Object.fromEntries(rosterData.map((x) => [x.enrollment_id, saved[x.enrollment_id] ?? ""]));
      setMarks(next);
      setLoadedMarks(next);
      setIsError(false);
    } catch (e) {
      if (requestId !== rosterRequestRef.current) return;
      setFeedback(getApiErrorMessage(e));
      setIsError(true);
    } finally {
      if (requestId === rosterRequestRef.current) setBusy(false);
    }
  }, [tenantId, institutionId, sectionId, date, sessionKind]);

  useEffect(() => {
    void loadRoster();
  }, [loadRoster]);

  const counts = useMemo(
    () => ({
      present: Object.values(marks).filter((x) => x === "PRESENT").length,
      absent: Object.values(marks).filter((x) => x === "ABSENT").length,
      leave: Object.values(marks).filter((x) => x === "ON_APPROVED_LEAVE").length,
    }),
    [marks],
  );

  const setMark = useCallback((id: string, status: Status) => {
    setMarks((v) => ({ ...v, [id]: status }));
  }, []);
  const [focusedRowId, setFocusedRowId] = useState("");

  function markAll(status: Status) {
    setMarks(Object.fromEntries(students.map((s) => [s.enrollment_id, status])));
  }

  const registerKey = [institutionId, sectionId, date, sessionKind, sessionKind === "PERIOD" ? slotId : ""].join("|");
  const locked = alreadySubmitted || submittedKey === registerKey;

  async function reloadRoster() {
    const unsaved = !locked && students.some((s) => (marks[s.enrollment_id] ?? "") !== (loadedMarks[s.enrollment_id] ?? ""));
    if (
      unsaved &&
      !(await confirm({
        title: "Reload the class list?",
        message: "The marks you have not submitted will be cleared.",
        confirmLabel: "Reload",
      }))
    )
      return;
    await loadRoster();
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    const of = chosenSection ? sectionDisplayLabel(chosenSection, classes) : "this class";
    const summary = notHeld
      ? "This session will be saved as not held."
      : `${counts.present} present, ${counts.absent} absent, ${counts.leave} on approved leave.`;
    const ok = await confirm({
      title: "Submit attendance?",
      message: `${of}, ${date}. ${summary} After you submit, you cannot change it here. A change then needs a correction request.`,
      confirmLabel: "Submit",
      confirmTone: "primary",
    });
    if (ok) await save();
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
      const response = await api.post(
        "/api/tenants/" + tenantId + "/academic/attendance/sessions",
        {
          institutionId,
          sectionId,
          subjectGroupId: null,
          timetableSlotId: sessionKind === "PERIOD" ? slotId : null,
          subjectAllocationId: sessionKind === "PERIOD" ? subjectAllocationId : null,
          attendanceDate: date,
          sessionKind,
          notHeld,
          entries: [],
        },
      );
      await api.post("/api/tenants/" + tenantId + "/academic/attendance/entries", {
        institutionId,
        attendanceSessionId: response.data.attendance_session_id,
        entries,
      });
      await api.post(
        "/api/tenants/" +
          tenantId +
          "/academic/attendance/sessions/" +
          response.data.attendance_session_id +
          "/submit",
        null,
        { params: { institutionId } },
      );
      setSubmittedKey(registerKey);
      setLoadedMarks(marks);
      setFeedback("Attendance submitted.");
      setIsError(false);
    } catch (e) {
      if (getPermissionDenialDetails(e)?.reasonCode === "STEP_IN_REQUIRED") {
        // Owner posts must step in (with a reason) before marking attendance themselves.
        setFeedback(
          "Attendance is normally marked by the teacher. Step in and write why to continue.",
        );
        setIsError(false); // a normal next step, not a failure (UX-09)
        setStepInOpen(true);
      } else {
        if ((e as { response?: { data?: { code?: string } } }).response?.data?.code === "ATTENDANCE_ALREADY_SUBMITTED")
          setSubmittedKey(registerKey);
        setFeedback(getApiErrorMessage(e));
        setIsError(true);
      }
    } finally {
      setBusy(false);
    }
  }

  const marked = Object.values(marks).filter(Boolean);
  const chosenSection = sections.find((item) => item.sectionId === sectionId);
  const exportTitle = `Attendance ${chosenSection ? sectionDisplayLabel(chosenSection, classes) : ""} ${date}`
    .replace(/[^\w .-]+/g, " ")
    .replace(/ +/g, " ")
    .trim();
  const exportColumns: ExportColumn<Student>[] = [
    [(student) => student.student_code, "Roll / ID"],
    [(student) => student.full_name, "Student"],
    [(student) => STATUS_TEXT[marks[student.enrollment_id] ?? ""] ?? "Not marked", "Attendance"],
  ];
  const periodIncomplete = sessionKind === "PERIOD" && (!slotId || !subjectAllocationId);
  const futureDate = date > today;
  const unmarked = notHeld ? 0 : students.filter((s) => !marks[s.enrollment_id]).length;
  // Why Submit is off, said next to the button.
  const blockReason =
    locked || students.length === 0
      ? ""
      : futureDate
        ? "You cannot submit attendance for a future date."
        : periodIncomplete
          ? "Choose the timetable period and subject first."
          : unmarked > 0
            ? "Mark every student to submit."
            : "";

  return (
    <div className="app-page">
      <PageHeader
        title="Attendance"
        description={
          canMark
            ? "Record attendance for the class and session you are teaching. Choose the class, then mark each student as Present (P), Absent (A) or On approved leave (L). The counts update as you mark."
            : "See the attendance teachers have marked for a class, and export it."
        }
      />

      {feedback && <Notice tone={isError ? "danger" : "success"}>{feedback}</Notice>}

      <section className="app-panel att-session" aria-label="Choose attendance session">
        <div className="att-filters">
          <SelectField
            autoSingle
            id="att-institution-id"
            label="Institution"
            aria-label="Institution"
            value={institutionId}
            onChange={(e) => {
              setInstitutionId(e.target.value);
              setSectionId("");
              clearPeriod();
            }}
            options={[
              { value: "", label: "-- Choose an institution --" },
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
            onChange={(e) => {
              setSectionId(e.target.value);
              clearPeriod();
            }}
            options={[
              {
                value: "",
                label: institutionId ? "-- Choose a section --" : "-- Choose institution first --",
              },
              ...sections
                .filter((s) => s.sectionId)
                .map((s) => ({
                  value: s.sectionId,
                  label: sectionDisplayLabel(s, classes),
                })),
            ]}
          />

          <DateField
            id="att-date"
            label="Attendance date"
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              clearPeriod();
            }}
            max={today}
            required
          />

          <SelectField
            id="att-session-kind"
            label="Session kind"
            value={sessionKind}
            onChange={(e) => setSessionKind(e.target.value as SessionKind)}
            options={[
              ...(institutionType !== "SCHOOL" ? [{ value: "PERIOD", label: "Period" }] : []),
              ...(pattern !== "TWICE_DAILY"
                ? [{ value: "DAILY", label: isSchool ? "Full day" : "Daily attendance" }]
                : []),
              ...(institutionType !== "COLLEGE" && pattern !== "FULL_DAY"
                ? [
                    { value: "SCHOOL_FIRST_HALF", label: "First half" },
                    { value: "SCHOOL_SECOND_HALF", label: "Second half" },
                  ]
                : []),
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
                  {
                    value: "",
                    label:
                      slots.length === 0
                        ? "No periods found"
                        : "Choose a period",
                  },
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
                  ...(subjectAllocationId
                    ? [
                        {
                          value: subjectAllocationId,
                          label: slots.find((s) => s.subject_allocation_id === subjectAllocationId)
                            ?.teacher_name
                            ? `Allocated: ${slots.find((s) => s.subject_allocation_id === subjectAllocationId)?.teacher_name}`
                            : "Selected subject",
                        },
                      ]
                    : []),
                  ...slots
                    .filter(
                      (s) =>
                        s.subject_allocation_id && s.subject_allocation_id !== subjectAllocationId,
                    )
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
              onClick={() => void reloadRoster()}
              disabled={busy || !institutionId || !sectionId}
              busy={busy}
            >
              Load class roster
            </Button>
          </div>
        </div>
      </section>

      {institutionId && sectionsState === "ready" && sections.length === 0 && (
        <Notice tone="info">
          No class sections to show. A section appears here once it is set up and your class or department is linked to
          you. Ask your admin.
        </Notice>
      )}
      {institutionId && sectionsState === "error" && (
        <Notice tone="warning">The class sections could not be loaded. Refresh the page to try again.</Notice>
      )}
      {sessionKind === "PERIOD" && sectionId && slots.length === 0 && (
        <Notice tone="info">
          No timetable periods found for this class and date. Pick another date, or check the timetable.
        </Notice>
      )}

      {canMark && locked && (
        <Notice tone="info">
          Attendance for this class and date is already submitted, so it can no longer be edited here.{" "}
          {canRequestCorrection ? (
            <>
              To change it, <Link to="/academic/attendance/corrections">raise an attendance correction request</Link>.
            </>
          ) : (
            "To change it, ask the class teacher to raise an attendance correction request. The Principal approves it."
          )}
        </Notice>
      )}

      {!canMark && (
        <Panel
          title="Class register"
          description={
            marked.length > 0
              ? `${counts.present} present, ${counts.absent} absent, ${counts.leave} on leave.`
              : "Attendance is marked by the teacher."
          }
          action={
            <div className="app-inline-actions">
              <Button
                size="sm"
                variant="secondary"
                disabled={marked.length === 0}
                onClick={() => {
                  if (!printAsPdf(exportTitle, exportColumns, students)) {
                    setFeedback("Allow pop-ups for this site to save the PDF.");
                    setIsError(true);
                  }
                }}
              >
                Save as PDF
              </Button>
              <Button
                size="sm"
                variant="secondary"
                disabled={marked.length === 0}
                onClick={() => downloadCsv(exportTitle, exportColumns, students)}
              >
                Download for Excel
              </Button>
            </div>
          }
        >
          {sectionId && !busy && students.length > 0 && marked.length === 0 && (
            <Notice tone="info">
              Attendance is not marked yet for this class, date and session.
            </Notice>
          )}
          <DataTable
            headers={["Roll / ID", "Student", "Attendance"]}
            ariaLabel="Class register"
            loading={busy && students.length === 0}
            empty={students.length === 0}
            emptyMessage={
              sectionId ? "No students in this class." : "Choose a class and section above."
            }
          >
            {students.map((student) => (
              <tr key={student.enrollment_id}>
                <td>{student.student_code}</td>
                <td>{student.full_name}</td>
                <td>{STATUS_TEXT[marks[student.enrollment_id] ?? ""] ?? "Not marked"}</td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      )}
      {canMark && <Form className="app-panel att-register" onSubmit={submit} aria-label="Class register">
        <header className="att-register__head">
          <div>
            <h2>Class register</h2>
            <p>
              Mark each student: P present, A absent, L on approved leave. You can also press P, A
              or L on a highlighted row.
            </p>
          </div>
          <div className="att-register__tools">
            <CheckboxField
              id="att-not-held"
              label="Session not held"
              disabled={locked}
              checked={notHeld}
              onChange={(e) => setNotHeld(e.target.checked)}
            />
            {!notHeld && !locked && students.length > 0 && (
              <>
                <Button
                  type="button"
                  variant="secondary"
                  size="sm"
                  onClick={() => markAll("PRESENT")}
                >
                  Mark all Present
                </Button>
                <Button type="button" variant="tertiary" size="sm" onClick={() => markAll("")}>
                  Clear all
                </Button>
              </>
            )}
          </div>
        </header>

        {busy && students.length === 0 ? (
          <SkeletonCard />
        ) : students.length === 0 ? (
          <p className="att-register__empty">
            No students to mark yet. Choose the class and section above and press "Load class
            roster". If that class has no students, add them under{" "}
            <Link to="/admin/students">Students</Link>.
          </p>
        ) : (
          <div className="att-roster" role="table" aria-label="Students to mark">
            <div className="att-roster__row att-roster__row--head" role="row">
              <span role="columnheader">Roll / ID</span>
              <span role="columnheader">Student</span>
              <span role="columnheader" className="att-roster__marks-head">
                Attendance
              </span>
            </div>
            {students.map((student, index) => (
              <AttendanceRosterRow
                key={student.enrollment_id}
                student={student}
                mark={marks[student.enrollment_id]}
                notHeld={notHeld}
                locked={locked}
                isTabStop={focusedRowId ? focusedRowId === student.enrollment_id : index === 0}
                onMark={setMark}
                onFocusRow={setFocusedRowId}
              />
            ))}
          </div>
        )}

        <footer className="att-savebar">
          <p className="att-savebar__summary" aria-live="polite">
            {notHeld ? (
              "This session will be saved as not held."
            ) : (
              <>
                <span className="att-chip att-chip--present">{counts.present} present</span>
                <span className="att-chip att-chip--absent">{counts.absent} absent</span>
                <span className="att-chip att-chip--leave">{counts.leave} on leave</span>
                {students.length > 0 && (
                  <span className="att-chip">
                    {Math.max(0, students.length - counts.present - counts.absent - counts.leave)}{" "}
                    not marked
                  </span>
                )}
              </>
            )}
          </p>
          {blockReason && <p className="app-note">{blockReason}</p>}
          <Button
            type="submit"
            disabled={
              busy ||
              students.length === 0 ||
              !institutionId ||
              !sectionId ||
              periodIncomplete ||
              locked ||
              futureDate ||
              unmarked > 0
            }
            busy={busy}
          >
            Submit attendance
          </Button>
        </footer>
      </Form>}
      {confirmDialog}

      {canMark && tenantId && (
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
    </div>
  );
}
