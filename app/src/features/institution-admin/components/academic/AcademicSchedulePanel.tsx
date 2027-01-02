import { useCallback, useEffect, useMemo, useState } from "react";
import { QuickRoomsDrawer } from "./QuickRoomsDrawer";
import { RoomEditModal } from "./RoomEditModal";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  Button,
  Panel,
  SelectField,
  TextField,
  Notice,
  EmptyState,
  CheckboxField,
} from "../../../../design-system/components";
import { SchoolBellSchedule } from "./SchoolBellSchedule";
import {
  institutionService,
  type InstitutionItem,
  type AcademicSessionItem,
  type SchoolClassItem,
  type ProgramItem,
  type ProgramYearItem,
  type SemesterItem,
  type PeriodStructureItem,
  type PeriodStructureSlot,
  type RoomItem,
} from "../../api/institutionService";

type Props = {
  tenantId: string;
  institution: InstitutionItem;
  schoolClasses: SchoolClassItem[];
  programs: ProgramItem[];
  readOnly?: boolean;
  /** Opens the Classes tab when there are no classes yet. */
  onAddClasses?: () => void;
};
const DAY_NAMES = [
  { value: 1, label: "Monday" },
  { value: 2, label: "Tuesday" },
  { value: 3, label: "Wednesday" },
  { value: 4, label: "Thursday" },
  { value: 5, label: "Friday" },
  { value: 6, label: "Saturday" },
  { value: 7, label: "Sunday" },
];
/** "HALL" -> "Hall", "LECTURE_HALL" -> "Lecture hall". Keeps the first letter capital. */
const sentenceCase = (code: string) => {
  const words = code.replaceAll("_", " ").toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
};
const explainFailure = (error: unknown) => {
  const message =
    error instanceof Error && !("response" in error) ? error.message : getApiErrorMessage(error);
  return (
    message +
    " Next, review the selected details and try again. Contact your institution Admin or EDU 360 support from the Support page if it continues."
  );
};

export function AcademicSchedulePanel({
  tenantId,
  institution,
  schoolClasses,
  programs,
  readOnly = false,
  onAddClasses,
}: Props) {
  const school = institution.institutionType === "SCHOOL";
  // Schools see the simple screen first; the full editor is one click away.
  const [advanced, setAdvanced] = useState(false);
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [structures, setStructures] = useState<PeriodStructureItem[]>([]);
  const [rooms, setRooms] = useState<RoomItem[]>([]);
  const [years, setYears] = useState<ProgramYearItem[]>([]);
  const [semesters, setSemesters] = useState<SemesterItem[]>([]);
  const [sessionId, setSessionId] = useState("");
  const [programId, setProgramId] = useState("");
  const [yearId, setYearId] = useState("");
  const [semesterId, setSemesterId] = useState("");
  const [groupName, setGroupName] = useState("");
  const [classGroupId, setClassGroupId] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [classIds, setClassIds] = useState<string[]>([]);
  const [name, setName] = useState("Daily periods");
  const [template, setTemplate] = useState(school ? "SCHOOL_STANDARD" : "COLLEGE_STANDARD");
  const [workingDays, setWorkingDays] = useState<number[]>([1, 2, 3, 4, 5]);
  const [slots, setSlots] = useState<PeriodStructureSlot[]>([]);
  const [roomName, setRoomName] = useState("");
  const [roomKind, setRoomKind] = useState<RoomItem["kind"]>("CLASSROOM");
  const [roomCapacity, setRoomCapacity] = useState("");
  const [quickRooms, setQuickRooms] = useState(false);
  const [editingRoom, setEditingRoom] = useState<RoomItem | null>(null);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [copyPlan, setCopyPlan] = useState<{ copied: string[]; skipped: string[] } | null>(null);
  const [copyPreviewed, setCopyPreviewed] = useState(false);
  const [copyCompleted, setCopyCompleted] = useState(false);
  useEffect(() => {
    setTemplate(school ? "SCHOOL_STANDARD" : "COLLEGE_STANDARD");
    setProgramId("");
    setYearId("");
    setSemesterId("");
    setGroupName("");
    setClassIds([]);
    setEditingId(null);
    setClassGroupId(null);
    setCopyPlan(null);
    setCopyPreviewed(false);
    setCopyCompleted(false);
  }, [school, institution.institutionId]);

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [s, p, r] = await Promise.all([
        institutionService.listAcademicSessions(tenantId, institution.institutionId),
        institutionService.listPeriodStructures(tenantId, institution.institutionId),
        institutionService.listRooms(tenantId, institution.institutionId),
      ]);
      setSessions(s);
      setStructures(p);
      setRooms(r);
      setSessionId((current) =>
        s.some((x) => x.academicSessionId === current)
          ? current
          : (s.find((x) => x.status === "ACTIVE")?.academicSessionId ??
            s[0]?.academicSessionId ??
            ""),
      );
    } catch (e) {
      setError(
        "The academic years, period structures and rooms could not be loaded. Check that the selected institution is correct, then reload. Contact your institution Admin or EDU 360 support from the Support page if it continues. " +
          getApiErrorMessage(e),
      );
    } finally {
      setLoading(false);
    }
  }, [tenantId, institution.institutionId]);
  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    if (!programId || school) return;
    let active = true;
    institutionService
      .listProgramYears(tenantId, institution.institutionId, programId)
      .then((items) => {
        if (!active) return;
        setYears(items);
        setYearId((current) => (items.some((x) => x.programYearId === current) ? current : ""));
      })
      .catch((e) => {
        if (active)
          setError(
            "Program years could not be loaded. Choose another program or reload, then contact your institution Admin or EDU 360 support if it continues. " +
              getApiErrorMessage(e),
          );
      });
    return () => {
      active = false;
    };
  }, [tenantId, institution.institutionId, programId, school]);
  useEffect(() => {
    if (!yearId || school) return;
    let active = true;
    institutionService
      .listSemesters(tenantId, institution.institutionId, yearId)
      .then((items) => {
        if (active) {
          setSemesters(items);
          setSemesterId((current) => (items.some((x) => x.semesterId === current) ? current : ""));
        }
      })
      .catch((e) => {
        if (active)
          setError(
            "Semesters could not be loaded. Choose another program year or reload, then contact your institution Admin or EDU 360 support if it continues. " +
              getApiErrorMessage(e),
          );
      });
    return () => {
      active = false;
    };
  }, [tenantId, institution.institutionId, yearId, school]);

  const applyTemplate = async () => {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const result = await institutionService.getPeriodTemplate(
        tenantId,
        institution.institutionId,
        template,
      );
      setSlots(
        result.map((x) => ({
          ...x,
          startTime: x.startTime.slice(0, 5),
          endTime: x.endTime.slice(0, 5),
        })),
      );
      setName(
        template === "SCHOOL_PRIMARY"
          ? "Primary day"
          : template === "COLLEGE_STANDARD"
            ? "College day"
            : "School day",
      );
      setMessage(
        "The template is ready to review. Check the start times and working days, then save it to create the period structure. Contact your institution Admin or EDU 360 support if you need help.",
      );
    } catch (e) {
      setError(
        (e instanceof Error ? e.message : getApiErrorMessage(e)) +
          " Next, review the selected values and try again. Contact your institution Admin or EDU 360 support from the Support page if it continues.",
      );
    } finally {
      setBusy(false);
    }
  };
  const acceptTemplate = async () => {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      if (!sessionId) throw new Error("Choose the academic year before accepting a template.");
      if (!name.trim())
        throw new Error("Enter a name for the period structure before accepting the template.");
      if (school && (!groupName.trim() || !classIds.length))
        throw new Error(
          "Name the class group and select at least one class before accepting the template.",
        );
      if (!school && !programId)
        throw new Error("Choose the college program before accepting the template.");
      const result = await institutionService.getPeriodTemplate(
        tenantId,
        institution.institutionId,
        template,
      );
      const prepared = result.map((x) => ({
        ...x,
        startTime: x.startTime.slice(0, 5),
        endTime: x.endTime.slice(0, 5),
      }));
      const payload = {
        academicSessionId: sessionId,
        name,
        workingDays,
        ...(school
          ? { classGroupName: groupName.trim(), classIds }
          : {
              programId,
              programYearId: semesterId ? null : yearId || null,
              semesterId: semesterId || null,
            }),
        slots: prepared,
      };
      await institutionService.createPeriodStructure(tenantId, institution.institutionId, payload);
      setSlots(prepared);
      setMessage(
        "The selected default template was accepted and saved for this academic year. Review its timings in the saved structure list before publishing; contact your institution Admin or EDU 360 support if anything needs adjustment.",
      );
      setGroupName("");
      setClassIds([]);
      await load();
    } catch (e) {
      setError(explainFailure(e));
    } finally {
      setBusy(false);
    }
  };
  const save = async () => {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      if (!sessionId)
        throw new Error(
          "An academic year is required before saving. Choose an academic year, then save again.",
        );

      if (!name.trim())
        throw new Error("A structure name is required. Enter a clear name before saving.");
      if (!slots.length)
        throw new Error(
          "A period template is required before saving. Apply a school or college template, review its times, then save.",
        );
      if (!workingDays.length)
        throw new Error(
          "At least one working day is required. Select one or more days, then save.",
        );
      if (school && (!groupName.trim() || !classIds.length))
        throw new Error(
          "A school class group needs a name and at least one class. Enter the group name and select its classes, then save.",
        );
      if (!school && !programId)
        throw new Error(
          "A college program is required for this period structure. Choose a program, then save.",
        );
      const payload = {
        academicSessionId: sessionId,
        name,
        workingDays,
        ...(school
          ? editingId
            ? { classGroupId }
            : { classGroupName: groupName.trim(), classIds }
          : {
              programId,
              programYearId: semesterId ? null : yearId || null,
              semesterId: semesterId || null,
            }),
        slots,
      };
      if (editingId)
        await institutionService.updatePeriodStructure(
          tenantId,
          institution.institutionId,
          editingId,
          payload,
        );
      else
        await institutionService.createPeriodStructure(
          tenantId,
          institution.institutionId,
          payload,
        );
      setMessage(
        editingId
          ? "The period structure was updated. The server confirmed there are no published timetable slots that would be orphaned. Review the new timings before publishing; contact your institution Admin or EDU 360 support if anything looks incorrect."
          : "The period structure was saved for the selected academic year. It now appears in the schedule list. Review the timings before publishing a timetable; contact your institution Admin or EDU 360 support if anything looks incorrect.",
      );
      setGroupName("");
      setClassIds([]);
      setClassGroupId(null);
      setEditingId(null);
      await load();
    } catch (e) {
      setError(explainFailure(e));
    } finally {
      setBusy(false);
    }
  };
  const previewCopy = async () => {
    if (!sessionId) {
      setError(
        "A target academic year is required to preview a copy. Choose the academic year, then preview again; contact your institution Admin if the year is unavailable.",
      );
      return;
    }
    setBusy(true);
    setError("");
    setMessage("");
    try {
      setCopyPlan(
        await institutionService.previewPeriodStructureCopy(
          tenantId,
          institution.institutionId,
          sessionId,
        ),
      );
      setCopyCompleted(false);
      setCopyPreviewed(true);
      setMessage(
        "The previous-year copy preview is ready. Review what will be copied and skipped before confirming. Contact your institution Admin or EDU 360 support if a schedule is missing.",
      );
    } catch (e) {
      setError(explainFailure(e));
    } finally {
      setBusy(false);
    }
  };
  const confirmCopy = async () => {
    if (!sessionId) {
      setError(
        "A target academic year is required before confirming the copy. Choose the academic year and try again; contact your institution Admin if it is unavailable.",
      );
      return;
    }
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const result = await institutionService.copyPreviousYearPeriodStructures(
        tenantId,
        institution.institutionId,
        sessionId,
      );
      setCopyPlan(result);
      setCopyCompleted(true);
      setCopyPreviewed(true);
      setMessage(
        `Copied ${result.copied.length} structure(s) and skipped ${result.skipped.length}. The previous academic year was not changed. Review the copied schedules before publishing; contact your institution Admin or EDU 360 support if anything needs attention.`,
      );
      await load();
    } catch (e) {
      setError(explainFailure(e));
    } finally {
      setBusy(false);
    }
  };
  const createRoom = async () => {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      if (roomCapacity && (!Number.isInteger(Number(roomCapacity)) || Number(roomCapacity) < 1 || Number(roomCapacity) > 10000))
        throw new Error("Room capacity must be a whole number from 1 to 10,000, or left empty.");
      await institutionService.createRoom(tenantId, institution.institutionId, {
        name: roomName,
        kind: roomKind,
        capacity: roomCapacity ? Number(roomCapacity) : null,
      });
      setRoomName("");
      setRoomCapacity("");
      setMessage(
        "The room was added to this institution. You can now select it when assigning a timetable slot. Contact your institution Admin or EDU 360 support if the room details need correction.",
      );
      setRooms(await institutionService.listRooms(tenantId, institution.institutionId));
    } catch (e) {
      setError(explainFailure(e));
    } finally {
      setBusy(false);
    }
  };
  const toggleRoom = async (room: RoomItem) => {
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await institutionService.setRoomStatus(
        tenantId,
        institution.institutionId,
        room.room_id,
        room.status === "ACTIVE" ? "INACTIVE" : "ACTIVE",
        room.row_version,
      );
      setRooms(await institutionService.listRooms(tenantId, institution.institutionId));
      setMessage(
        `${room.name} is now ${room.status === "ACTIVE" ? "inactive" : "active"}. Existing timetable labels are unchanged; inactive rooms cannot be assigned to new timetable slots. Review current timetable allocations and contact your institution Admin or EDU 360 support if this was unexpected.`,
      );
    } catch (e) {
      setError(explainFailure(e));
    } finally {
      setBusy(false);
    }
  };
  const addBreak = () => {
    setMessage(
      "A 10-minute break was added before period 2 and later periods were shifted. Review the times before saving; contact your institution Admin or EDU 360 support if you need help.",
    );
    setSlots((current) => {
      if (!current.length) return current;
      const index = current.findIndex((x) => !x.isBreak && x.periodNo === 2);
      const at = index > 0 ? index : current.length;
      const prior = current[at - 1];
      if (!prior) return current;
      const add = (time: string) => {
        const [h, m] = time.slice(0, 5).split(":").map(Number);
        const total = h * 60 + m + 10;
        return (
          String(Math.floor(total / 60) % 24).padStart(2, "0") +
          ":" +
          String(total % 60).padStart(2, "0")
        );
      };
      const start = prior.endTime.slice(0, 5),
        end = add(start);
      const shifted = current
        .slice(at)
        .map((x) => ({ ...x, startTime: add(x.startTime), endTime: add(x.endTime) }));
      return [
        ...current.slice(0, at),
        {
          slotOrder: at + 1,
          periodNo: null,
          startTime: start,
          endTime: end,
          isBreak: true,
          breakLabel: "Additional break",
        },
        ...shifted,
      ].map((x, i) => ({ ...x, slotOrder: i + 1 }));
    });
  };
  const editStructure = async (item: PeriodStructureItem) => {
    setError("");
    try {
      setSemesters([]);
      setYears([]);
      setEditingId(item.periodStructureId);
      setName(item.name);
      setWorkingDays(item.workingDays);
      setSlots(
        item.slots.map((s) => ({
          ...s,
          startTime: s.startTime.slice(0, 5),
          endTime: s.endTime.slice(0, 5),
        })),
      );
      setClassGroupId(item.classGroupId);
      setYearId("");
      setSemesterId("");
      if (school) {
        setGroupName(item.groupName || "");
        setClassIds(item.classIds || []);
      } else if (item.programId) {
        setProgramId(item.programId);
        const loadedYears = await institutionService.listProgramYears(
          tenantId,
          institution.institutionId,
          item.programId,
        );
        setYears(loadedYears);
        if (item.semesterId) {
          for (const year of loadedYears) {
            const loadedSemesters = await institutionService.listSemesters(
              tenantId,
              institution.institutionId,
              year.programYearId,
            );
            if (loadedSemesters.some((s) => s.semesterId === item.semesterId)) {
              setYearId(year.programYearId);
              setSemesters(loadedSemesters);
              setSemesterId(item.semesterId);
              break;
            }
          }
        } else {
          setYearId(item.programYearId || "");
          setSemesterId("");
        }
      }
      setMessage(
        "You are editing the selected structure. Saving will be refused if published timetable slots depend on it; affected class or program names will be shown. Contact your institution Admin or EDU 360 support if the scope needs correction.",
      );
    } catch (e) {
      setError(explainFailure(e));
    }
  };
  const currentStructures = useMemo(
    () => structures.filter((x) => x.academicSessionId === sessionId),
    [structures, sessionId],
  );

  if (loading)
    return (
      <Panel title="Bell schedule and rooms">
        <p className="app-form">Loading the academic year, schedules and rooms…</p>
      </Panel>
    );
  return (
    <>
      {school && !advanced ? (
        <SchoolBellSchedule
          tenantId={tenantId}
          institution={institution}
          schoolClasses={schoolClasses}
          sessions={sessions}
          sessionId={sessionId}
          onSessionChange={setSessionId}
          structures={structures}
          readOnly={readOnly}
          onChanged={load}
          onAdvanced={() => setAdvanced(true)}
          onAddClasses={onAddClasses}
        />
      ) : (
      <Panel
        action={
          school ? (
            <Button type="button" variant="secondary" size="sm" onClick={() => setAdvanced(false)}>
              Back to simple view
            </Button>
          ) : undefined
        }
        title={school ? "Bell schedule (advanced)" : "Program periods and bell schedule"}
        description={
          school
            ? "Set the daily periods and breaks for a group of classes. A class can be in only one group each year."
            : "Create a base period structure for a college program, with an optional program-year or semester override."
        }
      >
        <div className="app-form app-stack">
          {error && <Notice tone="danger">{error}</Notice>}
          {message && <Notice tone="success">{message}</Notice>}
          {readOnly && (
            <Notice tone="info">
              Support inspection is read-only. Ask the institution Admin to make schedule or room
              changes.
            </Notice>
          )}
          <div className="app-form-grid">
            <SelectField
              id="c2-academic-year"
              label="Academic year"
              value={sessionId}
              onChange={(e) => {
                setSessionId(e.target.value);
                setCopyPlan(null);
                setCopyPreviewed(false);
              }}
            >
              <option value="">Choose academic year</option>
              {sessions.map((s) => (
                <option key={s.academicSessionId} value={s.academicSessionId}>
                  {s.sessionLabel}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="c2-period-template"
              label="Default template"
              value={template}
              onChange={(e) => setTemplate(e.target.value)}
            >
              {school ? (
                <>
                  <option value="SCHOOL_STANDARD">
                    School — 8 periods, 40 minutes, lunch after period 4
                  </option>
                  <option value="SCHOOL_PRIMARY">
                    Primary — 6 periods, 35 minutes, lunch after period 3
                  </option>
                </>
              ) : (
                <option value="COLLEGE_STANDARD">
                  College — 6 periods, 50 minutes, lunch after period 3
                </option>
              )}
            </SelectField>
            <TextField
              id="c2-structure-name"
              label="Structure name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              disabled={readOnly}
            />
          </div>
          <div className="app-inline-actions">
            <Button
              type="button"
              variant="secondary"
              disabled={readOnly || busy}
              onClick={() => void applyTemplate()}
            >
              Apply template
            </Button>
            <Button
              type="button"
              disabled={readOnly || busy || !!editingId}
              onClick={() => void acceptTemplate()}
            >
              Accept template and save
            </Button>
          </div>
          <fieldset disabled={readOnly || busy} className="app-check-row">
            <legend>Working days</legend>
            {DAY_NAMES.map((d) => (
              <CheckboxField
                key={d.value}
                id={`c2-working-day-${d.value}`}
                label={d.label}
                checked={workingDays.includes(d.value)}
                onChange={(e) =>
                  setWorkingDays((v) =>
                    e.target.checked ? [...v, d.value] : v.filter((x) => x !== d.value),
                  )
                }
              />
            ))}
          </fieldset>
          {school ? (
            <>
              <TextField
                id="c2-class-group-name"
                label="Class group name (for example Nursery–UKG, 1–5, 6–8 or 9–12)"
                value={groupName}
                onChange={(e) => setGroupName(e.target.value)}
                disabled={readOnly}
              />
              <fieldset disabled={readOnly || busy} className="app-check-row">
                <legend>Classes in this group</legend>
                {schoolClasses.length === 0 ? (
                  <EmptyState
                    title="No school classes yet"
                    description="Add school classes first, then return here to group them and configure their timings. If classes should already be listed, contact your institution Admin or EDU 360 support."
                  />
                ) : (
                  schoolClasses.map((c) => (
                    <CheckboxField
                      key={c.classId}
                      id={`c2-class-${c.classId}`}
                      label={c.className}
                      checked={classIds.includes(c.classId)}
                      onChange={(e) =>
                        setClassIds((v) =>
                          e.target.checked ? [...v, c.classId] : v.filter((x) => x !== c.classId),
                        )
                      }
                    />
                  ))
                )}
              </fieldset>
            </>
          ) : (
            <>
              <SelectField
                id="c2-program"
                label="Program"
                value={programId}
                onChange={(e) => {
                  setProgramId(e.target.value);
                  setYearId("");
                  setSemesterId("");
                  setYears([]);
                  setSemesters([]);
                }}
              >
                <option value="">Choose program</option>
                {programs.map((p) => (
                  <option key={p.programId} value={p.programId}>
                    {p.programName}
                  </option>
                ))}
              </SelectField>
              <SelectField
                id="c2-program-year"
                label="Program year or semester override (optional)"
                value={yearId}
                onChange={(e) => {
                  setYearId(e.target.value);
                  setSemesterId("");
                  setSemesters([]);
                }}
              >
                <option value="">Use program-wide schedule</option>
                {years.map((y) => (
                  <option key={y.programYearId} value={y.programYearId}>
                    {y.label}
                  </option>
                ))}
              </SelectField>
              <SelectField
                id="c2-semester"
                label="Semester override (optional)"
                value={semesterId}
                onChange={(e) => setSemesterId(e.target.value)}
              >
                <option value="">No semester override</option>
                {semesters.map((s) => (
                  <option key={s.semesterId} value={s.semesterId}>
                    {s.label}
                  </option>
                ))}
              </SelectField>
            </>
          )}
          <div className="app-schedule-slot-list">
            <div className="app-schedule-card">
              <strong>Periods and breaks</strong>
              <Button
                type="button"
                variant="secondary"
                disabled={readOnly || busy || !slots.length}
                onClick={addBreak}
              >
                Add 10-minute break
              </Button>
            </div>
            {slots.length === 0 ? (
              <p>Apply a template to start. You can then review the generated period times.</p>
            ) : (
              slots.map((s) => (
                <div key={s.slotOrder} className="app-schedule-slot">
                  <span>{s.isBreak ? s.breakLabel || "Break" : `Period ${s.periodNo}`}</span>
                  <TextField
                    id={`c2-slot-start-${s.slotOrder}`}
                    label="Start"
                    type="time"
                    value={s.startTime}
                    disabled={readOnly || busy}
                    onChange={(e) =>
                      setSlots((v) =>
                        v.map((x) =>
                          x.slotOrder === s.slotOrder ? { ...x, startTime: e.target.value } : x,
                        ),
                      )
                    }
                  />
                  <TextField
                    id={`c2-slot-end-${s.slotOrder}`}
                    label="End"
                    type="time"
                    value={s.endTime}
                    disabled={readOnly || busy}
                    onChange={(e) =>
                      setSlots((v) =>
                        v.map((x) =>
                          x.slotOrder === s.slotOrder ? { ...x, endTime: e.target.value } : x,
                        ),
                      )
                    }
                  />
                </div>
              ))
            )}
          </div>
          <div className="app-inline-actions">
            <Button
              type="button"
              disabled={readOnly || busy || !sessionId}
              onClick={() => void save()}
            >
              {busy ? "Saving…" : editingId ? "Update period structure" : "Save period structure"}
            </Button>
            {editingId && (
              <Button
                type="button"
                variant="secondary"
                disabled={busy}
                onClick={() => {
                  setEditingId(null);
                  setClassGroupId(null);
                  setMessage("");
                }}
              >
                Cancel edit
              </Button>
            )}
            <Button
              type="button"
              variant="secondary"
              disabled={readOnly || busy || !sessionId}
              onClick={() => void previewCopy()}
            >
              Preview previous-year copy
            </Button>
          </div>
          {copyPlan && copyPreviewed && (
            <div className="app-copy-preview">
              <h4>{copyCompleted ? "Copy result" : "Copy preview"}</h4>
              <p>
                {copyCompleted ? "Copied" : "Will copy"} ({copyPlan.copied.length})
              </p>
              {copyPlan.copied.length ? (
                copyPlan.copied.map((x) => <div key={x}>{x}</div>)
              ) : (
                <p>Nothing new to copy.</p>
              )}
              <p>
                {copyCompleted ? "Skipped" : "Will skip"} ({copyPlan.skipped.length})
              </p>
              {copyPlan.skipped.map((x) => (
                <div key={x}>{x}</div>
              ))}
              {!copyCompleted && (
                <Button
                  type="button"
                  disabled={readOnly || busy || !copyPlan.copied.length}
                  onClick={() => void confirmCopy()}
                >
                  Confirm copy
                </Button>
              )}
            </div>
          )}
          <div className="app-schedule-list">
            <h3>Saved structures for this academic year</h3>
            {currentStructures.length === 0 ? (
              <EmptyState
                title="No period structures yet"
                description="Apply a template and save a structure, or preview a copy from the previous academic year."
              />
            ) : (
              currentStructures.map((x) => (
                <div key={x.periodStructureId} className="app-schedule-card">
                  <strong>{x.name}</strong>
                  <span>{x.groupName || x.programName}</span>
                  <span>
                    {(x.slots ?? []).filter((s) => !s.isBreak).length} periods ·{" "}
                    {(x.workingDays ?? []).length} working days
                  </span>
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={readOnly || busy}
                    onClick={() => void editStructure(x)}
                  >
                    Edit schedule
                  </Button>
                </div>
              ))
            )}
          </div>
        </div>
      </Panel>
      )}
      <Panel
        title="Rooms and learning spaces"
        description="Rooms you add here can be chosen in the timetable."
      >
        <div className="app-form app-stack">
          <div className="app-form-grid">
            <TextField
              id="c2-room-name"
              label="Room name"
              value={roomName}
              onChange={(e) => setRoomName(e.target.value)}
              disabled={readOnly}
            />
            <SelectField
              id="c2-room-kind"
              label="Kind"
              value={roomKind}
              onChange={(e) => setRoomKind(e.target.value as RoomItem["kind"])}
            >
              <option value="CLASSROOM">Classroom</option>
              <option value="LAB">Lab</option>
              <option value="GROUND">Ground</option>
              <option value="HALL">Hall</option>
              <option value="OTHER">Other</option>
            </SelectField>
            <TextField
              id="c2-room-capacity"
              label="Capacity (optional)"
              type="number"
              min="1"
              max="10000"
              value={roomCapacity}
              onChange={(e) => setRoomCapacity(e.target.value)}
              disabled={readOnly}
            />
          </div>
          <div className="app-inline-actions">
            <Button
              type="button"
              disabled={readOnly || busy || !roomName.trim()}
              onClick={() => void createRoom()}
            >
              Add room
            </Button>
            <Button type="button" variant="secondary" disabled={readOnly || busy} onClick={() => setQuickRooms(true)}>
              Add many rooms
            </Button>
          </div>
          {quickRooms && (
            <QuickRoomsDrawer
              tenantId={tenantId}
              institutionId={institution.institutionId}
              rooms={rooms}
              onClose={() => setQuickRooms(false)}
              onDone={async () => setRooms(await institutionService.listRooms(tenantId, institution.institutionId))}
            />
          )}
          {rooms.length === 0 ? (
            <EmptyState
              title="No rooms registered"
              description="Add classrooms, labs, grounds or halls to make them available for timetable planning."
            />
          ) : (
            rooms.map((r) => (
              <div className="app-schedule-card" key={r.room_id}>
                <strong>{r.name || "Unnamed room - add a name"}</strong>
                <span>
                  {r.kind ? sentenceCase(r.kind) : "Type not set"} ·{" "}
                  {r.capacity != null ? `${r.capacity} seats` : "Capacity not set"} ·{" "}
                  {r.status ? sentenceCase(r.status) : ""}
                </span>
                <div className="app-inline-actions">
                  <Button
                    type="button"
                    variant="secondary"
                    aria-label={`Edit ${r.name || "room"}`}
                    disabled={readOnly || busy || !r.row_version}
                    onClick={() => setEditingRoom(r)}
                  >
                    Edit
                  </Button>
                  <Button
                    type="button"
                    variant="secondary"
                    disabled={readOnly || busy}
                    onClick={() => void toggleRoom(r)}
                  >
                    {r.status === "ACTIVE" ? "Deactivate" : "Activate"}
                  </Button>
                </div>
              </div>
            ))
          )}
          {editingRoom && (
            <RoomEditModal
              key={editingRoom.room_id}
              tenantId={tenantId}
              institutionId={institution.institutionId}
              room={editingRoom}
              rooms={rooms}
              onClose={() => setEditingRoom(null)}
              onSaved={async (saved) => {
                setEditingRoom(null);
                setError("");
                setMessage(`${saved.name} was saved. Timetable slots that use this room show the new details.`);
                setRooms(await institutionService.listRooms(tenantId, institution.institutionId));
              }}
            />
          )}
        </div>
      </Panel>
    </>
  );
}
